package com.pbit.api.domain.term.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pbit.api.domain.term.dto.response.TermSummaryResponse;
import com.pbit.api.domain.term.entity.TermCode;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.support.TestJwtConfig;

import jakarta.persistence.EntityManager;

// 실제 PostgreSQL(Flyway 스키마·약관 초기 데이터)에서 현재 약관 기준을 확인한다. 시각은 TestJwtConfig.NOW로 고정한다
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TermService.class, TermServiceTest.Config.class})
class TermServiceTest {

	@TestConfiguration
	static class Config {

		@Bean
		Clock clock() {
			return Clock.fixed(TestJwtConfig.NOW, ZoneOffset.UTC);
		}

	}

	@Autowired
	private TermService termService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 가입_약관은_필수_3개이고_MARKETING은_목록에_없다() {
		assertThat(termService.getCurrentTerms())
				.extracting(term -> term.termCode() + ":" + term.required())
				.containsExactly("SERVICE:true", "PRIVACY:true", "AGE_14:true");
		assertThat(termService.getCurrentTerm("AGE_14").title()).isEqualTo("만 14세 이상");
		assertThatThrownBy(() -> termService.getCurrentTerm("MARKETING"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode").isEqualTo(ErrorCode.TERM_NOT_FOUND);
	}

	@Test
	void 시행이_종료된_약관은_목록에서_빠지고_상세는_404() {
		endServiceAt(Timestamp.from(TestJwtConfig.NOW.minus(Duration.ofDays(1))));

		assertThat(termService.getCurrentTerms()).extracting(TermSummaryResponse::termCode).doesNotContain(TermCode.SERVICE);
		assertThatThrownBy(() -> termService.getCurrentTerm("SERVICE"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode").isEqualTo(ErrorCode.TERM_NOT_FOUND);
	}

	@Test
	void 종료_시각이_아직_오지_않은_약관은_목록과_상세에_남는다() {
		endServiceAt(Timestamp.from(TestJwtConfig.NOW.plus(Duration.ofDays(1))));

		assertThat(termService.getCurrentTerms()).extracting(TermSummaryResponse::termCode).contains(TermCode.SERVICE);
		assertThat(termService.getCurrentTerm("SERVICE").termCode()).isEqualTo(TermCode.SERVICE);
	}

	private void endServiceAt(Timestamp endedAt) {
		jdbcTemplate.update("UPDATE terms SET ended_at = ? WHERE code = 'SERVICE'", endedAt);
		entityManager.clear();
	}

}
