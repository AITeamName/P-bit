package com.pbit.api.domain.term.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pbit.api.domain.term.entity.Term;

public interface TermRepository extends JpaRepository<Term, Long> {

	/**
	 * 코드별로 시행 중인 최신 버전 약관만 조회한다.
	 * 시행 중 = 시행일이 지났고 종료 전 (ended_at이 없거나 now 이후).
	 */
	@Query("""
		SELECT t FROM Term t
		WHERE (t.endedAt IS NULL OR t.endedAt > :now)
		AND t.effectiveAt = (
			SELECT MAX(t2.effectiveAt) FROM Term t2
			WHERE t2.code = t.code AND t2.effectiveAt <= :now
			AND (t2.endedAt IS NULL OR t2.endedAt > :now)
		)
		ORDER BY t.id
		""")
	List<Term> findAllCurrent(@Param("now") Instant now);

}
