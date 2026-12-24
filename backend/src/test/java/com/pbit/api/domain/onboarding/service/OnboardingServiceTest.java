package com.pbit.api.domain.onboarding.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.pbit.api.domain.onboarding.dto.request.OnboardingStartRequest;
import com.pbit.api.domain.session.entity.CoachingMode;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.service.CoachingSessionService;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.SelfReportedLevel;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.domain.user.service.UserService;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.infra.ai.AiClient;
import com.pbit.api.infra.ai.dto.AiEnums;
import com.pbit.api.infra.ai.dto.response.TaskResponse;
import com.pbit.api.support.TestJwtConfig;

import jakarta.persistence.EntityManager;

// 실제 PostgreSQL(Flyway 스키마)에 저장해 회원·세션 변경을 확인한다. AI 서버는 목이다. 테스트마다 롤백된다.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OnboardingService.class, UserService.class, CoachingSessionService.class, OnboardingServiceTest.Config.class})
class OnboardingServiceTest {

	@TestConfiguration
	static class Config {

		@Bean
		Clock clock() {
			return Clock.fixed(TestJwtConfig.NOW, ZoneOffset.UTC);
		}

	}

	@Autowired
	private OnboardingService onboardingService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@MockitoBean
	private AiClient aiClient;

	private UUID userId;

	@BeforeEach
	void 회원을_저장한다() {
		userId = userRepository.saveAndFlush(
				User.createLocal("dohyun@example.com", "$2a$10$hash", "도현", TestJwtConfig.NOW)).getId();
		givenTask(AiEnums.Domain.MARKETING, "fixed_marketing_001");
		givenTask(AiEnums.Domain.CODING, "fixed_coding_001");
	}

	@Test
	void 처음_시작하면_목적과_레벨을_저장하고_온보딩_세션을_새로_만든다() {
		OnboardingStartResult result = start(Domain.MARKETING, SelfReportedLevel.INTERMEDIATE);

		assertThat(result.resumed()).isFalse();
		assertThat(result.response().task().taskId()).isEqualTo("fixed_marketing_001");
		assertThat(result.response().task().situation()).isEqualTo("fixed_marketing_001 상황 문구");
		assertThat(result.response().mode()).isEqualTo(CoachingMode.DIAGNOSE);
		assertThat(result.response().isOnboarding()).isTrue();
		assertThat(result.response().levelAvailable()).isTrue();

		Map<String, Object> user = jdbcTemplate.queryForMap(
				"SELECT domain, self_reported_level, onboarding_completed FROM users WHERE id = ?", userId);
		assertThat(user.get("domain")).isEqualTo("MARKETING");
		assertThat(user.get("self_reported_level")).isEqualTo("INTERMEDIATE");
		assertThat(user.get("onboarding_completed")).isEqualTo(false);

		Map<String, Object> session = jdbcTemplate.queryForMap("SELECT * FROM coaching_sessions WHERE id = ?",
				result.response().sessionId());
		assertThat(session.get("user_id")).isEqualTo(userId);
		assertThat(session.get("mode")).isEqualTo("DIAGNOSE");
		assertThat(session.get("is_onboarding")).isEqualTo(true);
		assertThat(session.get("channel")).isEqualTo("WEB");
		assertThat(session.get("domain")).isEqualTo("MARKETING");
		assertThat(session.get("task_id")).isEqualTo("fixed_marketing_001");
		assertThat(session.get("status")).isEqualTo("IN_PROGRESS");
	}

	@Test
	void 같은_목적으로_다시_시작하면_진행_중인_세션을_이어_쓰고_레벨만_바꾼다() {
		UUID first = start(Domain.MARKETING, SelfReportedLevel.BEGINNER).response().sessionId();

		OnboardingStartResult again = start(Domain.MARKETING, SelfReportedLevel.ADVANCED);

		assertThat(again.resumed()).isTrue();
		assertThat(again.response().sessionId()).isEqualTo(first);
		assertThat(sessionStatuses()).containsExactly("IN_PROGRESS");
		assertThat(jdbcTemplate.queryForObject("SELECT self_reported_level FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("ADVANCED");
	}

	@Test
	void 목적을_바꾸면_이전_세션은_이탈_처리하고_새_세션을_만든다() {
		UUID first = start(Domain.MARKETING, SelfReportedLevel.BEGINNER).response().sessionId();

		OnboardingStartResult changed = start(Domain.CODING, SelfReportedLevel.BEGINNER);

		assertThat(changed.resumed()).isFalse();
		assertThat(changed.response().sessionId()).isNotEqualTo(first);
		assertThat(statusOf(first)).isEqualTo("ABANDONED");
		assertThat(statusOf(changed.response().sessionId())).isEqualTo("IN_PROGRESS");
		assertThat(jdbcTemplate.queryForObject("SELECT domain FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("CODING");
	}

	@Test
	void 같은_목적이라도_AI_서버_과제가_바뀌었으면_새_세션을_만든다() {
		UUID first = start(Domain.MARKETING, SelfReportedLevel.BEGINNER).response().sessionId();
		givenTask(AiEnums.Domain.MARKETING, "fixed_marketing_002");

		OnboardingStartResult again = start(Domain.MARKETING, SelfReportedLevel.BEGINNER);

		assertThat(again.resumed()).isFalse();
		assertThat(statusOf(first)).isEqualTo("ABANDONED");
		assertThat(again.response().task().taskId()).isEqualTo("fixed_marketing_002");
	}

	@Test
	void 이미_온보딩을_마친_회원은_409이고_AI_서버를_부르지_않는다() {
		markOnboardingCompleted();

		assertThatThrownBy(() -> start(Domain.MARKETING, SelfReportedLevel.BEGINNER))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ONBOARDING_ALREADY_COMPLETED));
		verify(aiClient, never()).getTask(any());
		assertThat(sessionStatuses()).isEmpty();
	}

	@Test
	void 과제를_받는_사이_온보딩이_끝났으면_저장하지_않고_409() {
		// 처음 확인은 통과하고, AI 서버를 부르는 동안 다른 요청이 온보딩을 끝낸 상황
		given(aiClient.getTask(AiEnums.Domain.MARKETING)).willAnswer(invocation -> {
			markOnboardingCompleted();
			return task(AiEnums.Domain.MARKETING, "fixed_marketing_001");
		});

		assertThatThrownBy(() -> start(Domain.MARKETING, SelfReportedLevel.BEGINNER))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ONBOARDING_ALREADY_COMPLETED));
		assertThat(sessionStatuses()).isEmpty();
	}

	@Test
	void 탈퇴한_회원은_401_TOKEN_INVALID() {
		jdbcTemplate.update("UPDATE users SET deleted_at = now() WHERE id = ?", userId);
		entityManager.clear();

		assertThatThrownBy(() -> start(Domain.MARKETING, SelfReportedLevel.BEGINNER))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOKEN_INVALID));
		verify(aiClient, never()).getTask(any());
	}

	@ParameterizedTest
	@MethodSource("invalidTasks")
	void AI_서버_과제가_계약과_다르면_INTERNAL_ERROR이고_아무것도_저장하지_않는다(TaskResponse.Task invalid) {
		given(aiClient.getTask(AiEnums.Domain.MARKETING)).willReturn(
				new TaskResponse(new TaskResponse.Meta("req-1", "v1.0"), AiEnums.Domain.MARKETING, invalid));

		assertThatThrownBy(() -> start(Domain.MARKETING, SelfReportedLevel.BEGINNER))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
		assertThat(sessionStatuses()).isEmpty();
		assertThat(jdbcTemplate.queryForObject("SELECT domain FROM users WHERE id = ?", String.class, userId)).isNull();
	}

	static Stream<TaskResponse.Task> invalidTasks() {
		return Stream.of(
				null, // task 없음
				new TaskResponse.Task(" ", "상황 문구"), // taskId 빈 값
				new TaskResponse.Task("a".repeat(65), "상황 문구"), // taskId 65자 (task_id VARCHAR(64))
				new TaskResponse.Task("fixed_marketing_001", " ")); // situation 빈 값
	}

	@Test
	void 세션을_읽은_뒤_다른_요청이_세션을_바꿨으면_덮어쓰지_않고_409() {
		UUID first = start(Domain.MARKETING, SelfReportedLevel.BEGINNER).response().sessionId();
		// 이 요청이 세션을 읽어 둔 뒤, 다른 요청(진단 API)이 같은 세션을 바꾼 상황
		entityManager.find(CoachingSession.class, first);
		jdbcTemplate.update("UPDATE coaching_sessions SET version = version + 1 WHERE id = ?", first);

		assertThatThrownBy(() -> onboardingService.start(userId,
				new OnboardingStartRequest(Domain.CODING, SelfReportedLevel.BEGINNER)))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SESSION_STATE_INVALID));
		assertThat(sessionStatuses()).containsExactly("IN_PROGRESS");
	}

	@Test
	void AI_서버_장애는_그대로_전달하고_회원_정보를_바꾸지_않는다() {
		given(aiClient.getTask(AiEnums.Domain.MARKETING)).willThrow(new BusinessException(ErrorCode.AI_UNAVAILABLE));

		assertThatThrownBy(() -> start(Domain.MARKETING, SelfReportedLevel.BEGINNER))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
		assertThat(sessionStatuses()).isEmpty();
		assertThat(jdbcTemplate.queryForObject("SELECT domain FROM users WHERE id = ?", String.class, userId)).isNull();
	}

	private OnboardingStartResult start(Domain domain, SelfReportedLevel level) {
		OnboardingStartResult result = onboardingService.start(userId, new OnboardingStartRequest(domain, level));
		entityManager.flush();
		entityManager.clear();
		return result;
	}

	private void markOnboardingCompleted() {
		jdbcTemplate.update("UPDATE users SET onboarding_completed = true WHERE id = ?", userId);
		entityManager.clear();
	}

	private List<String> sessionStatuses() {
		return jdbcTemplate.queryForList("SELECT status FROM coaching_sessions WHERE user_id = ?", String.class, userId);
	}

	private String statusOf(UUID sessionId) {
		return jdbcTemplate.queryForObject("SELECT status FROM coaching_sessions WHERE id = ?", String.class, sessionId);
	}

	private void givenTask(AiEnums.Domain domain, String taskId) {
		given(aiClient.getTask(domain)).willReturn(task(domain, taskId));
	}

	private static TaskResponse task(AiEnums.Domain domain, String taskId) {
		return new TaskResponse(new TaskResponse.Meta("req-1", "v1.0"), domain,
				new TaskResponse.Task(taskId, taskId + " 상황 문구"));
	}

}
