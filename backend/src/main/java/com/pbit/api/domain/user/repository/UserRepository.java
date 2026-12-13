package com.pbit.api.domain.user.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pbit.api.domain.user.entity.AuthProvider;
import com.pbit.api.domain.user.entity.User;

import jakarta.persistence.LockModeType;

public interface UserRepository extends JpaRepository<User, UUID> {

	// 탈퇴 회원도 포함한다 (DB UNIQUE가 탈퇴 여부와 무관하게 걸려 있음)
	boolean existsByEmail(String email);

	boolean existsByNickname(String nickname);

	Optional<User> findByEmail(String email);

	// 탈퇴 회원도 나온다 (deleted_at 조건 없음). 탈퇴 여부는 서비스에서 판단한다
	Optional<User> findByProviderAndProviderId(AuthProvider provider, String providerId);

	// 행 잠금(SELECT ... FOR UPDATE). 같은 회원의 요청이 동시에 들어와도 한 트랜잭션씩 처리하게 한다 (예: 온보딩 시작 중복 클릭)
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT u FROM User u WHERE u.id = :id")
	Optional<User> findByIdForUpdate(@Param("id") UUID id);

}
