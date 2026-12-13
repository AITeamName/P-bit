package com.pbit.api.infra.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.global.logging.RequestIdFilter;
import com.pbit.api.infra.ai.config.AiClientConfig;
import com.pbit.api.infra.ai.config.AiProperties;
import com.pbit.api.infra.ai.dto.AiEnums.AfterAuthoredBy;
import com.pbit.api.infra.ai.dto.AiEnums.Channel;
import com.pbit.api.infra.ai.dto.AiEnums.Domain;
import com.pbit.api.infra.ai.dto.AiEnums.Language;
import com.pbit.api.infra.ai.dto.AiEnums.MeasuredLevel;
import com.pbit.api.infra.ai.dto.AiEnums.Mode;
import com.pbit.api.infra.ai.dto.request.AmbiguityCheckRequest;
import com.pbit.api.infra.ai.dto.request.AnalyzeRequest;
import com.pbit.api.infra.ai.dto.request.AssembleAfterRequest;
import com.pbit.api.infra.ai.dto.response.AnalyzeResponse;
import com.pbit.api.infra.ai.dto.response.AssembleAfterResponse;
import com.pbit.api.infra.ai.dto.response.FallbackResponse;
import com.pbit.api.infra.ai.dto.response.TaskResponse;

// FastAPI를 MockRestServiceServer로 대신한다. DB·네트워크 없이 실행된다 (interfaces.md 4·5·6장)
@ExtendWith(OutputCaptureExtension.class)
class AiClientTest {

	private static final String BASE_URL = "http://ai.test";
	private static final String TOKEN = "test-internal-token";
	private static final String KEY = "idem-key-1";

	private MockRestServiceServer server;
	private AiClient aiClient;

	@BeforeEach
	void setUp() {
		AiProperties properties = new AiProperties(BASE_URL, TOKEN, null, null);
		RestClient.Builder builder = AiClientConfig.aiRestClientBuilder(properties);
		server = MockRestServiceServer.bindTo(builder).build();
		aiClient = new AiClient(builder.build(), properties, Duration.ZERO);
		MDC.put(RequestIdFilter.MDC_KEY, "req-1");
	}

	@AfterEach
	void tearDown() {
		MDC.remove(RequestIdFilter.MDC_KEY);
	}

	@Test
	void 정상_응답을_DTO로_돌려주고_내부_헤더와_snake_case_본문을_보낸다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("X-Internal-Token", TOKEN))
				.andExpect(header("X-Request-Id", "req-1"))
				.andExpect(header("Idempotency-Key", KEY))
				.andExpect(content().json("""
						{"mode":"diagnose","channel":"web","domain":"marketing","language":"ko",
						 "prompt_text":"보고서 써줘","revision_count":0}
						""", org.springframework.test.json.JsonCompareMode.STRICT))
				.andRespond(withSuccess(ANALYZE_OK, MediaType.APPLICATION_JSON));

		AnalyzeResponse response = aiClient.analyze(analyzeRequest(), KEY);

		assertThat(response.degraded()).isFalse();
		assertThat(response.meta().rubricVersion()).isEqualTo("v1.0");
		assertThat(response.level().measuredLevel()).isEqualTo(MeasuredLevel.INTERMEDIATE);
		assertThat(response.level().measuredLevel().levelCode()).isEqualTo("LV2");
		assertThat(response.elements().toString()).isEqualTo("{\"purpose\":{\"present\":true,\"spans\":[]}}");
		server.verify();
	}

	@Test
	void degraded_응답은_에러로_바꾸지_않고_그대로_돌려준다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withSuccess("""
						{"meta":{"rubric_version":"v1.0","degraded":true,"warnings":["JUDGE_TIMEOUT"]},
						 "elements":null,"span_labels":null,"level":null,
						 "ambiguity":{"hits":[],"matched_rules":[]},
						 "metrics":{"fulfillment_rate":null,"prompt_char_len":6,"revision_count":0},
						 "copy":{"probe":null,"good_points":null,"weak_points":null}}
						""", MediaType.APPLICATION_JSON));

		AnalyzeResponse response = aiClient.analyze(analyzeRequest(), KEY);

		assertThat(response.degraded()).isTrue();
		assertThat(response.level()).isNull();
		// JSON null은 JsonNode 필드에 NullNode로 들어오므로 DTO에서 Java null로 맞춘다 (DB에 JSON null이 아니라 SQL NULL로 저장되게)
		assertThat(response.elements()).isNull();
		assertThat(response.spanLabels()).isNull();
		assertThat(response.copy().goodPoints()).isNull();
		assertThat(response.copy().weakPoints()).isNull();
		assertThat(response.meta().warnings()).containsExactly("JUDGE_TIMEOUT");
		server.verify();
	}

	@Test
	void After_조립_정상_응답을_DTO로_받고_요청의_element_flags_before는_bool_맵으로_보낸다() {
		// 요청·응답 예시는 interfaces.md 3.4 그대로다 (request_id는 Spring이 본문에 넣지 않는다)
		server.expect(once(), requestTo(BASE_URL + "/v1/assemble/after"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("Idempotency-Key", KEY))
				.andExpect(content().json("""
						{"mode":"diagnose","domain":"marketing",
						 "before_prompt_text":"이번 분기 캠페인 성과 보고서를 작성해줘",
						 "selected_attributes":["information_volume"],
						 "drilldown_values":{"information_volume":"brief_only"},
						 "element_flags_before":{"purpose":true,"audience":false,"length":false,"format":false,"persona":false,"clarity":true},
						 "generate_answers":true}
						""", org.springframework.test.json.JsonCompareMode.STRICT))
				.andRespond(withSuccess(ASSEMBLE_OK, MediaType.APPLICATION_JSON));

		AssembleAfterResponse response = aiClient.assembleAfter(assembleAfterRequest(), KEY);

		assertThat(response.meta().rubricVersion()).isEqualTo("v1.0");
		assertThat(response.meta().assemblyRetry()).isZero();
		assertThat(response.afterPromptText()).isEqualTo("이번 분기 캠페인 성과를 핵심만 간단하게 정리한 보고서를 작성해줘.");
		assertThat(response.afterAuthoredBy()).isEqualTo(AfterAuthoredBy.SYSTEM_ASSEMBLED);
		assertThat(response.elementFlagsAfter().get("length").get("present").asBoolean()).isTrue();
		assertThat(response.elementFlagsAfter().get("length").get("spans").get(0).get("evidence").asString())
				.isEqualTo("핵심만 간단하게");
		assertThat(response.constraintCheck().passed()).isTrue();
		assertThat(response.constraintCheck().rule()).isEqualTo("after_set ⊆ (before_set ∪ picked_set)");
		assertThat(response.answers().before()).startsWith("캠페인 성과 요약");
		assertThat(response.answers().after()).startsWith("① 매출 12%↑");
		server.verify();
	}

	@Test
	void After_조립과_답변_생성이_실패하면_assembly_failed와_null_answers를_그대로_받는다() {
		// 조립 실패면 after_prompt_text에 Before가 그대로 담긴다 (interfaces.md 3.4)
		server.expect(once(), requestTo(BASE_URL + "/v1/assemble/after"))
				.andRespond(withSuccess("""
						{"meta":{"request_id":"req-1","rubric_version":"v1.0","assembly_retry":2,
						         "warnings":["ASSEMBLY_CONSTRAINT_VIOLATION","ANSWER_GENERATION_FAILED"]},
						 "after_prompt_text":"이번 분기 캠페인 성과 보고서를 작성해줘",
						 "after_authored_by":"assembly_failed",
						 "element_flags_after":{"purpose":{"present":true,"spans":[]},"clarity":{"present":true,"spans":[]}},
						 "constraint_check":{"passed":false,"added_elements":["persona"],"rule":"after_set ⊆ (before_set ∪ picked_set)"},
						 "answers":null}
						""", MediaType.APPLICATION_JSON));

		AssembleAfterResponse response = aiClient.assembleAfter(assembleAfterRequest(), KEY);

		assertThat(response.afterAuthoredBy()).isEqualTo(AfterAuthoredBy.ASSEMBLY_FAILED);
		assertThat(response.afterPromptText()).isEqualTo("이번 분기 캠페인 성과 보고서를 작성해줘");
		assertThat(response.meta().warnings()).containsExactly("ASSEMBLY_CONSTRAINT_VIOLATION", "ANSWER_GENERATION_FAILED");
		assertThat(response.constraintCheck().passed()).isFalse();
		assertThat(response.constraintCheck().addedElements()).containsExactly("persona");
		assertThat(response.answers()).isNull();
		server.verify();
	}

	@Test
	void After_조립_응답의_element_flags_after가_JSON_null이면_Java_null로_받는다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/assemble/after"))
				.andRespond(withSuccess("""
						{"meta":{"request_id":"req-1","rubric_version":"v1.0","assembly_retry":0,"warnings":[]},
						 "after_prompt_text":"이번 분기 캠페인 성과 보고서를 작성해줘","after_authored_by":"assembly_failed",
						 "element_flags_after":null,"constraint_check":null,"answers":null}
						""", MediaType.APPLICATION_JSON));

		AssembleAfterResponse response = aiClient.assembleAfter(assembleAfterRequest(), KEY);

		assertThat(response.elementFlagsAfter()).isNull();
		server.verify();
	}

	@Test
	void 과제_조회는_GET으로_보내고_Idempotency_Key를_보내지_않는다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/tasks/marketing"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header("X-Internal-Token", "test-internal-token"))
				.andExpect(header("X-Request-Id", "req-1"))
				.andExpect(headerDoesNotExist("Idempotency-Key"))
				.andRespond(withSuccess("""
						{"meta":{"request_id":"req-1","rubric_version":"v1.0"},
						 "domain":"marketing",
						 "task":{"task_id":"fixed_marketing_001","title":"캠페인 성과 보고서","description":"과제 설명"}}
						""", MediaType.APPLICATION_JSON));

		TaskResponse response = aiClient.getTask(Domain.MARKETING);

		assertThat(response.domain()).isEqualTo(Domain.MARKETING);
		assertThat(response.task().taskId()).isEqualTo("fixed_marketing_001");
		assertThat(response.task().title()).isEqualTo("캠페인 성과 보고서");
		assertThat(response.task().description()).isEqualTo("과제 설명");
		server.verify();
	}

	@Test
	void 과제_조회가_UNSUPPORTED_DOMAIN이면_재시도하지_않고_INTERNAL_ERROR() {
		server.expect(once(), requestTo(BASE_URL + "/v1/tasks/etc"))
				.andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
						.body(error("UNSUPPORTED_DOMAIN", "")));

		assertThatThrownBy(() -> aiClient.getTask(Domain.ETC))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
		server.verify();
	}

	@Test
	void 과제_조회도_503이면_1번_재시도한다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/tasks/study"))
				.andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.APPLICATION_JSON)
						.body(error("RUBRIC_NOT_LOADED", "")));
		server.expect(once(), requestTo(BASE_URL + "/v1/tasks/study"))
				.andRespond(withSuccess("""
						{"meta":{"request_id":"req-1","rubric_version":"v1.0"},"domain":"study",
						 "task":{"task_id":"fixed_study_001","title":"t","description":"d"}}
						""", MediaType.APPLICATION_JSON));

		assertThat(aiClient.getTask(Domain.STUDY).task().taskId()).isEqualTo("fixed_study_001");
		server.verify();
	}

	@Test
	void 모호표현_검사는_Idempotency_Key를_보내지_않는다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/ambiguity/check"))
				.andExpect(headerDoesNotExist("Idempotency-Key"))
				.andExpect(content().json("{\"text\":\"적당히 짧게\",\"language\":\"ko\"}"))
				.andRespond(withSuccess("""
						{"meta":{"request_id":"req-1","rubric_version":"v1.0"},
						 "ambiguity":{"hits":[{"text":"적당히","start":0,"end":3,"rule":"delegation"}],"matched_rules":["delegation"]},
						 "clarity":false}
						""", MediaType.APPLICATION_JSON));

		var response = aiClient.checkAmbiguity(new AmbiguityCheckRequest("적당히 짧게", Language.KO));

		assertThat(response.clarity()).isFalse();
		assertThat(response.ambiguity().matchedRules()).containsExactly("delegation");
		server.verify();
	}

	@Test
	void 사용량_한도_429는_재시도하지_않고_AI_RATE_LIMITED와_Retry_After를_전달한다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
						.header(HttpHeaders.RETRY_AFTER, "7")
						.contentType(MediaType.APPLICATION_JSON)
						.body(error("UPSTREAM_RATE_LIMIT", "지금은 요청이 많아요.")));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_RATE_LIMITED);
					assertThat(e.getRetryAfter()).isEqualTo("7");
					assertThat(e.getUserMessage()).isEqualTo("지금은 요청이 많아요.");
				});
		server.verify();
	}

	@Test
	void 판정_실패_502는_재시도하지_않고_fallback을_camelCase로_동봉한다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withStatus(HttpStatus.BAD_GATEWAY)
						.contentType(MediaType.APPLICATION_JSON)
						.body("""
								{"error":{"code":"JUDGE_INVALID_JSON","message":"dev only","user_message":"지금은 분석이 어려워요.","retryable":true},
								 "fallback":{"ambiguity":{"hits":[{"text":"간단하게","start":18,"end":22,"rule":"vague_quantity"}],"matched_rules":["vague_quantity"]},
								             "metrics":{"prompt_char_len":27,"revision_count":0}}}
								"""));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_INVALID_RESPONSE);
					assertThat(e.getUserMessage()).isEqualTo("지금은 분석이 어려워요.");
					FallbackResponse fallback = (FallbackResponse) e.getFallback();
					assertThat(fallback.ambiguity().matchedRules()).containsExactly("vague_quantity");
					assertThat(fallback.ambiguity().hits().get(0).start()).isEqualTo(18);
					assertThat(fallback.metrics().promptCharLen()).isEqualTo(27);
				});
		server.verify();
	}

	@Test
	void 부팅_중_503은_같은_Idempotency_Key로_1회_재시도해_성공하면_정상_응답이다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andExpect(header("Idempotency-Key", KEY))
				.andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
						.contentType(MediaType.APPLICATION_JSON)
						.body(error("RUBRIC_NOT_LOADED", "잠시 후 다시 시도해주세요.")));
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andExpect(header("Idempotency-Key", KEY))
				.andRespond(withSuccess(ANALYZE_OK, MediaType.APPLICATION_JSON));

		AnalyzeResponse response = aiClient.analyze(analyzeRequest(), KEY);

		assertThat(response.meta().rubricVersion()).isEqualTo("v1.0");
		server.verify();
	}

	@Test
	void 부팅_중_503이_재시도에도_계속되면_AI_UNAVAILABLE() {
		server.expect(twice(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
						.contentType(MediaType.APPLICATION_JSON)
						.body(error("RUBRIC_NOT_LOADED", "점검 중이에요.")));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE);
					assertThat(e.getUserMessage()).isEqualTo("점검 중이에요.");
				});
		server.verify();
	}

	@Test
	void 연결_실패는_1회_재시도하고_계속_실패하면_AI_UNAVAILABLE() {
		server.expect(twice(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withException(new ConnectException("Connection refused")));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
		server.verify();
	}

	@Test
	void 응답_타임아웃은_재시도하지_않고_AI_UNAVAILABLE() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withException(new HttpTimeoutException("request timed out")));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
		server.verify();
	}

	@Test
	void 내부_토큰_불일치_401은_AI_UNAVAILABLE이고_AI_문구를_내보내지_않는다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withStatus(HttpStatus.UNAUTHORIZED)
						.contentType(MediaType.APPLICATION_JSON)
						.body(error("UNAUTHORIZED", "토큰 오류")));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE);
					assertThat(e.getUserMessage()).isNull();
				});
		server.verify();
	}

	@Test
	void 요청_검증_실패_400은_INTERNAL_ERROR() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withStatus(HttpStatus.BAD_REQUEST)
						.contentType(MediaType.APPLICATION_JSON)
						.body(error("VALIDATION_ERROR", "입력 오류")));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
		server.verify();
	}

	@Test
	void 프롬프트가_너무_짧은_422는_PROMPT_TOO_SHORT로_전달한다() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT)
						.contentType(MediaType.APPLICATION_JSON)
						.body(error("PROMPT_TOO_SHORT", "프롬프트를 조금만 더 적어주세요")));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PROMPT_TOO_SHORT);
					assertThat(e.getUserMessage()).isEqualTo("프롬프트를 조금만 더 적어주세요");
				});
		server.verify();
	}

	@Test
	void 에러_봉투_없는_Nginx_504는_재시도하지_않고_AI_UNAVAILABLE() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withStatus(HttpStatus.GATEWAY_TIMEOUT)
						.contentType(MediaType.TEXT_HTML)
						.body("<html>504 Gateway Time-out</html>"));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
		server.verify();
	}

	@Test
	void 에러_봉투_없는_Nginx_413은_INTERNAL_ERROR() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withStatus(HttpStatus.CONTENT_TOO_LARGE)
						.contentType(MediaType.TEXT_HTML)
						.body("<html>413 Request Entity Too Large</html>"));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
		server.verify();
	}

	@Test
	void 모르는_열거형_값이_오면_기본값으로_바꾸지_않고_INTERNAL_ERROR() {
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withSuccess(ANALYZE_OK.replace("\"intermediate\"", "\"expert\""), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
		server.verify();
	}

	@Test
	void 계약과_다른_응답의_값은_로그에_남기지_않는다(CapturedOutput output) {
		String leaked = "LEAK-CHECK 이번 분기 마케팅 보고서 써줘";
		server.expect(once(), requestTo(BASE_URL + "/v1/analyze"))
				.andRespond(withSuccess(ANALYZE_OK.replace("\"prompt_char_len\":6", "\"prompt_char_len\":\"" + leaked + "\""),
						MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> aiClient.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
		assertThat(output).contains("AI response does not match the contract")
				.contains("prompt_char_len")
				.doesNotContain("LEAK-CHECK");
	}

	@Test
	void AI_설정이_비어_있으면_호출하지_않고_AI_UNAVAILABLE() {
		AiClient unconfigured = new AiClient(RestClient.create(), new AiProperties("", "", null, null), Duration.ZERO);

		assertThatThrownBy(() -> unconfigured.analyze(analyzeRequest(), KEY))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
	}

	private static AssembleAfterRequest assembleAfterRequest() {
		Map<String, Boolean> flagsBefore = new java.util.LinkedHashMap<>();
		flagsBefore.put("purpose", true);
		flagsBefore.put("audience", false);
		flagsBefore.put("length", false);
		flagsBefore.put("format", false);
		flagsBefore.put("persona", false);
		flagsBefore.put("clarity", true);
		return new AssembleAfterRequest(Mode.DIAGNOSE, Domain.MARKETING, "이번 분기 캠페인 성과 보고서를 작성해줘",
				List.of("information_volume"), Map.of("information_volume", "brief_only"), flagsBefore, true);
	}

	private static AnalyzeRequest analyzeRequest() {
		return new AnalyzeRequest(Mode.DIAGNOSE, Channel.WEB, Domain.MARKETING, null, null, Language.KO,
				"보고서 써줘", null, null, null, 0, null);
	}

	private static String error(String code, String userMessage) {
		return """
				{"error":{"code":"%s","message":"dev only","user_message":"%s","retryable":false}}
				""".formatted(code, userMessage);
	}

	// interfaces.md 3.4 응답 예시
	private static final String ASSEMBLE_OK = """
			{"meta":{"request_id":"9ab2...","rubric_version":"v1.0","assembly_retry":0,"warnings":[]},
			 "after_prompt_text":"이번 분기 캠페인 성과를 핵심만 간단하게 정리한 보고서를 작성해줘.",
			 "after_authored_by":"system_assembled",
			 "element_flags_after":{
			   "purpose":{"present":true,"spans":[{"start":0,"end":18,"evidence":"이번 분기 캠페인 성과를"}]},
			   "length":{"present":true,"spans":[{"start":19,"end":29,"evidence":"핵심만 간단하게"}]},
			   "audience":{"present":false,"spans":[]},
			   "format":{"present":false,"spans":[]},
			   "persona":{"present":false,"spans":[]},
			   "clarity":{"present":true,"spans":[]}},
			 "constraint_check":{"passed":true,"added_elements":[],"rule":"after_set ⊆ (before_set ∪ picked_set)"},
			 "answers":{"before":"캠페인 성과 요약: 매출 전년 대비 8% 증가, 신규 고객 유입 확대되었습니다. (세부 지표는 첨부 참고)",
			            "after":"① 매출 12%↑ ② 신규 고객 320명 확보 ③ 재구매율 8%p↑ — 핵심 수치 3가지만 정리했습니다."}}
			""";

	private static final String ANALYZE_OK = """
			{"meta":{"request_id":"req-1","rubric_version":"v1.0","judge_model":"m","element_set_size":6,
			         "degraded":false,"warnings":[],"latency_ms":1840},
			 "elements":{"purpose":{"present":true,"spans":[]}},
			 "span_labels":[],
			 "ambiguity":{"hits":[],"matched_rules":[]},
			 "metrics":{"fulfillment_rate":0.333,"fulfilled_count":2,"element_set_size":6,"prompt_char_len":6,"revision_count":0},
			 "level":{"measured_level":"intermediate","level_label":"Lv.2 중급","gate_basis":"axis1_fulfillment",
			          "next_level_threshold":"4/6","mutable":true},
			 "copy":{"probe":"…","attribute_options":["length"],"good_points":[],"weak_points":[]},
			 "axis_logging":{"axis2_specificity_score":61,"axis3_reason_text":null}}
			""";


}
