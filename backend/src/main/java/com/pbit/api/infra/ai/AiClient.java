package com.pbit.api.infra.ai;

import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.infra.ai.config.AiProperties;
import com.pbit.api.infra.ai.dto.AiEnums.Domain;
import com.pbit.api.infra.ai.dto.request.AmbiguityCheckRequest;
import com.pbit.api.infra.ai.dto.request.AnalyzeRequest;
import com.pbit.api.infra.ai.dto.request.AssembleAfterRequest;
import com.pbit.api.infra.ai.dto.response.AiErrorResponse;
import com.pbit.api.infra.ai.dto.response.AmbiguityCheckResponse;
import com.pbit.api.infra.ai.dto.response.AnalyzeResponse;
import com.pbit.api.infra.ai.dto.response.AssembleAfterResponse;
import com.pbit.api.infra.ai.dto.response.FallbackResponse;
import com.pbit.api.infra.ai.dto.response.TaskResponse;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

// FastAPI 채점 서버 호출 (interfaces.md 3·4·5·6장)
// - 재시도: 연결 실패·503만 1회 (0.5s 후, 같은 Idempotency-Key). 응답 타임아웃·502·429·degraded는 재시도하지 않는다
// - 에러: HTTP 상태가 아니라 AI 서버 error.code로 대응을 고른다 (6.2)
// - 200 + degraded는 에러가 아니다. 그대로 돌려준다
// - 로그에 prompt_text·내부 토큰을 남기지 않는다
@Slf4j
@Component
public class AiClient {

	static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
	private static final Duration DEFAULT_RETRY_DELAY = Duration.ofMillis(500);
	private static final int MAX_ATTEMPTS = 2; // 처음 1회 + 재시도 1회
	private static final JsonMapper ERROR_MAPPER = JsonMapper.builder().build();

	private final RestClient aiRestClient;
	private final AiProperties properties;
	private final Duration retryDelay;

	@Autowired
	public AiClient(RestClient aiRestClient, AiProperties properties) {
		this(aiRestClient, properties, DEFAULT_RETRY_DELAY);
	}

	// 테스트에서 재시도 대기를 줄일 때 사용
	AiClient(RestClient aiRestClient, AiProperties properties, Duration retryDelay) {
		this.aiRestClient = aiRestClient;
		this.properties = properties;
		this.retryDelay = retryDelay;
	}

	// POST /v1/analyze (3.3). idempotencyKey는 프론트가 만든 값을 그대로 넘긴다 (5.2)
	public AnalyzeResponse analyze(AnalyzeRequest request, String idempotencyKey) {
		return post("/v1/analyze", request, idempotencyKey, AnalyzeResponse.class);
	}

	// POST /v1/assemble/after (3.4)
	public AssembleAfterResponse assembleAfter(AssembleAfterRequest request, String idempotencyKey) {
		return post("/v1/assemble/after", request, idempotencyKey, AssembleAfterResponse.class);
	}

	// POST /v1/ambiguity/check (3.12). 부작용이 없어 Idempotency-Key를 보내지 않는다
	public AmbiguityCheckResponse checkAmbiguity(AmbiguityCheckRequest request) {
		return post("/v1/ambiguity/check", request, null, AmbiguityCheckResponse.class);
	}

	// GET /v1/tasks/{domain} (3.14, BE 제안). 조회라 Idempotency-Key를 보내지 않는다. etc는 호출 전에 막는다
	public TaskResponse getTask(Domain domain) {
		return call(HttpMethod.GET, "/v1/tasks/" + domain.value(), null, null, TaskResponse.class);
	}

	private <T> T post(String path, Object body, String idempotencyKey, Class<T> responseType) {
		return call(HttpMethod.POST, path, body, idempotencyKey, responseType);
	}

	private <T> T call(HttpMethod method, String path, Object body, String idempotencyKey, Class<T> responseType) {
		if (!properties.isConfigured()) {
			log.error("AI server is not configured (AI_BASE_URL or AI_INTERNAL_TOKEN missing): path={}", path);
			throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
		}
		for (int attempt = 1; ; attempt++) {
			Result<T> result = send(method, path, body, idempotencyKey, responseType);
			boolean lastAttempt = attempt >= MAX_ATTEMPTS;
			if (result.retryable() && !lastAttempt) {
				log.warn("AI call failed, retrying once: path={}, reason={}", path, result.reason());
				sleep();
				continue;
			}
			if (result.success()) {
				return result.body();
			}
			throw toException(path, result);
		}
	}

	private <T> Result<T> send(HttpMethod method, String path, Object body, String idempotencyKey,
			Class<T> responseType) {
		try {
			RestClient.RequestBodySpec spec = aiRestClient.method(method)
					.uri(path)
					.headers(headers -> {
						if (idempotencyKey != null) {
							headers.set(IDEMPOTENCY_KEY_HEADER, idempotencyKey);
						}
					});
			if (body != null) {
				spec.contentType(MediaType.APPLICATION_JSON).body(body);
			}
			return spec.exchange((request, response) -> {
						HttpStatusCode status = response.getStatusCode();
						if (status.is2xxSuccessful()) {
							try {
								return Result.success(response.bodyTo(responseType));
							} catch (RestClientException e) {
								return Result.invalidBody(e);
							}
						}
						return Result.error(status.value(), readError(response.getBody().readAllBytes()),
								response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
					});
		} catch (ResourceAccessException e) {
			return Result.ioFailure(e);
		}
	}

	private BusinessException toException(String path, Result<?> result) {
		if (result.ioFailure() != null) {
			log.error("AI server unreachable or timed out: path={}, reason={}", path, result.reason());
			return new BusinessException(ErrorCode.AI_UNAVAILABLE);
		}
		if (result.invalidBody() != null) {
			// 계약과 다른 응답 (모르는 열거형 값, 깨진 JSON 등). 서버 쪽 문제로 본다 (KAN-90 결정)
			// 예외 메시지에는 응답 값(프롬프트 조각일 수 있음)이 그대로 들어가므로 남기지 않는다. 예외 종류와 필드 위치만 남긴다
			log.error("AI response does not match the contract: path={}, reason={}, field={}",
					path, result.reason(), result.invalidField());
			return new BusinessException(ErrorCode.INTERNAL_ERROR);
		}

		AiErrorResponse.Error error = result.error() != null ? result.error().error() : null;
		String code = error != null ? error.code() : null;
		String userMessage = error != null ? error.userMessage() : null;
		log.warn("AI server returned an error: path={}, status={}, code={}, message={}",
				path, result.status(), code, error != null ? error.message() : null);

		if (code != null) {
			switch (code) {
				case "PROMPT_TOO_SHORT":
					return new BusinessException(ErrorCode.PROMPT_TOO_SHORT, userMessage, null, null);
				case "JUDGE_INVALID_JSON":
					return new BusinessException(ErrorCode.AI_INVALID_RESPONSE, userMessage,
							FallbackResponse.from(result.error().fallback()), null);
				case "UPSTREAM_RATE_LIMIT":
					log.warn("AI rate limited: path={}, retryAfter={}", path, result.retryAfter());
					return new BusinessException(ErrorCode.AI_RATE_LIMITED, userMessage, null, result.retryAfter());
				case "RUBRIC_NOT_LOADED":
					return new BusinessException(ErrorCode.AI_UNAVAILABLE, userMessage, null, null);
				case "UNAUTHORIZED":
					// 내부 토큰 불일치는 서버 설정 문제다. 사용자에게 401을 보내지 않는다
					log.error("AI internal token rejected: path={}", path);
					return new BusinessException(ErrorCode.AI_UNAVAILABLE);
				case "VALIDATION_ERROR":
				case "UNSUPPORTED_DOMAIN":
					// Spring이 요청을 잘못 만든 것이다. UNSUPPORTED_DOMAIN은 대응이 정해질 때까지 같은 처리 (KAN-90 결정)
					log.error("AI server rejected the request: path={}, code={}", path, code);
					return new BusinessException(ErrorCode.INTERNAL_ERROR);
				default:
					break;
			}
		}

		// 에러 봉투가 없거나 모르는 code: Nginx 응답(504·413) 등 (interfaces.md 9장 논의 사항 10, KAN-90 결정)
		if (result.status() >= 500) {
			return new BusinessException(ErrorCode.AI_UNAVAILABLE);
		}
		log.error("Unexpected AI server response: path={}, status={}, code={}", path, result.status(), code);
		return new BusinessException(ErrorCode.INTERNAL_ERROR);
	}

	private static AiErrorResponse readError(byte[] body) {
		if (body == null || body.length == 0) {
			return null;
		}
		try {
			return ERROR_MAPPER.readValue(body, AiErrorResponse.class);
		} catch (JacksonException e) {
			return null;
		}
	}

	private void sleep() {
		try {
			Thread.sleep(retryDelay.toMillis());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
		}
	}

	// 연결 자체가 안 된 경우만 요청이 AI 서버에 도착하지 않은 것이다 (4.2)
	private static boolean isConnectionFailure(ResourceAccessException e) {
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConnectException || cause instanceof HttpConnectTimeoutException) {
				return true;
			}
		}
		return false;
	}

	private record Result<T>(
			T body,
			int status,
			AiErrorResponse error,
			String retryAfter,
			ResourceAccessException ioFailure,
			RestClientException invalidBody
	) {

		static <T> Result<T> success(T body) {
			return new Result<>(body, 200, null, null, null, null);
		}

		static <T> Result<T> error(int status, AiErrorResponse error, String retryAfter) {
			return new Result<>(null, status, error, retryAfter, null, null);
		}

		static <T> Result<T> ioFailure(ResourceAccessException e) {
			return new Result<>(null, 0, null, null, e, null);
		}

		static <T> Result<T> invalidBody(RestClientException e) {
			return new Result<>(null, 200, null, null, null, e);
		}

		boolean success() {
			return ioFailure == null && invalidBody == null && error == null && status == 200;
		}

		// 연결 실패, 503 (부팅 중 등)
		boolean retryable() {
			if (ioFailure != null) {
				return isConnectionFailure(ioFailure);
			}
			return status == 503;
		}

		String reason() {
			if (ioFailure != null) {
				return rootCause(ioFailure).getClass().getSimpleName();
			}
			if (invalidBody != null) {
				return rootCause(invalidBody).getClass().getSimpleName();
			}
			return "status " + status;
		}

		// 계약과 다른 필드의 위치 (예: AnalyzeResponse["metrics"]->Metrics["prompt_char_len"]). 값은 담지 않는다
		String invalidField() {
			for (Throwable cause = invalidBody; cause != null; cause = cause.getCause()) {
				if (cause instanceof JacksonException jacksonException) {
					return jacksonException.getPathReference();
				}
			}
			return null;
		}

		private static Throwable rootCause(Throwable throwable) {
			Throwable root = throwable;
			while (root.getCause() != null) {
				root = root.getCause();
			}
			return root;
		}

	}

}
