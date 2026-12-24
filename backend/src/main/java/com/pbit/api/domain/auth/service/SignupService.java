package com.pbit.api.domain.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pbit.api.domain.auth.dto.request.SignupRequest;
import com.pbit.api.domain.auth.dto.request.SignupRequest.Agreement;
import com.pbit.api.domain.auth.entity.ClientType;
import com.pbit.api.domain.term.entity.Term;
import com.pbit.api.domain.term.entity.TermCode;
import com.pbit.api.domain.term.repository.TermRepository;
import com.pbit.api.domain.user.entity.AuthProvider;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.entity.UserTermAgreement;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.domain.user.repository.UserTermAgreementRepository;
import com.pbit.api.domain.user.validation.UserRules;
import com.pbit.api.global.auth.JwtTokenProvider;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SignupService {

	// V1__init.sql의 UNIQUE 이름. 앞의 둘은 PostgreSQL 기본 이름이다
	private static final String EMAIL_UNIQUE = "users_email_key";
	private static final String NICKNAME_UNIQUE = "users_nickname_key";
	private static final String PROVIDER_UNIQUE = "uq_users_provider";

	private final UserRepository userRepository;
	private final UserTermAgreementRepository userTermAgreementRepository;
	private final TermRepository termRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenProvider jwtTokenProvider;
	private final RefreshTokenService refreshTokenService;
	private final Clock clock;

	@Transactional(readOnly = true)
	public boolean isEmailAvailable(String email) {
		return !userRepository.existsByEmail(UserRules.normalizeEmail(email));
	}

	@Transactional(readOnly = true)
	public boolean isNicknameAvailable(String nickname) {
		return !userRepository.existsByNickname(UserRules.normalizeNickname(nickname));
	}

	// 형식 검증(@Valid)은 컨트롤러에서 끝난 상태로 들어온다.
	// 검사 순서: 비밀번호 확인 → 필수 약관 → 이메일 중복 → 닉네임 중복
	@Transactional
	public SignupResult signup(SignupRequest request) {
		if (!request.password().equals(request.passwordConfirm())) {
			throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
		}

		String email = UserRules.normalizeEmail(request.email());
		String nickname = UserRules.normalizeNickname(request.nickname());
		return register(email, nickname, request.agreements(),
			now -> User.createLocal(email, passwordEncoder.encode(request.password()), nickname, now));
	}

	// Google 신규 가입. 이메일은 사용자 입력이 아니라 Google이 인증한 값이다.
	// 검사 순서: 이미 가입한 Google 회원 → 필수 약관 → 이메일 중복 → 닉네임 중복
	@Transactional
	public SignupResult signupGoogle(GoogleProfile profile, String rawNickname, List<Agreement> agreements) {
		// 같은 토큰으로 두 번 가입하면 두 번째는 이미 쓴 토큰이다
		if (userRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, profile.providerId()).isPresent()) {
			throw new BusinessException(ErrorCode.SIGNUP_TOKEN_INVALID);
		}

		String email = UserRules.normalizeEmail(profile.email());
		String nickname = UserRules.normalizeNickname(rawNickname);
		return register(email, nickname, agreements,
			now -> User.createGoogle(email, profile.providerId(), nickname, now));
	}

	// 필수 약관·중복을 확인하고 회원과 약관 동의를 저장한 뒤 토큰을 발급한다
	private SignupResult register(String email, String nickname, List<Agreement> agreements, Function<Instant, User> userFactory) {
		Instant now = clock.instant();
		List<Term> currentTerms = termRepository.findAllCurrent(now);
		Set<TermCode> agreedCodes = agreements.stream()
			.filter(Agreement::agreed)
			.map(Agreement::termCode)
			.collect(Collectors.toSet());
		boolean allRequiredAgreed = currentTerms.stream()
			.filter(Term::isRequired)
			.allMatch(term -> agreedCodes.contains(term.getCode()));
		if (!allRequiredAgreed) {
			throw new BusinessException(ErrorCode.REQUIRED_TERMS_NOT_AGREED);
		}

		if (userRepository.existsByEmail(email)) {
			throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
		}
		if (userRepository.existsByNickname(nickname)) {
			throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
		}

		User user = saveUser(userFactory.apply(now));

		userTermAgreementRepository.saveAll(currentTerms.stream()
			.map(term -> new UserTermAgreement(user.getId(), term.getId(), agreedCodes.contains(term.getCode()), now))
			.toList());

		String accessToken = jwtTokenProvider.issueAccessToken(user.getId(), user.getRole().name());
		IssuedRefreshToken refreshToken = refreshTokenService.issue(user.getId(), ClientType.WEB);
		return new SignupResult(user.getId(), accessToken, jwtTokenProvider.accessTokenExpiresInSeconds(),
			user.isOnboardingCompleted(), refreshToken.rawToken());
	}

	// 중복 확인과 저장 사이에 같은 이메일·닉네임·Google 회원으로 동시에 가입하면 DB UNIQUE에서 걸린다.
	// 이때도 500이 아니라 확인에서 걸린 것과 같은 에러 코드로 응답한다
	private User saveUser(User user) {
		try {
			return userRepository.saveAndFlush(user);
		} catch (DataIntegrityViolationException e) {
			String constraint = violatedConstraintName(e);
			if (EMAIL_UNIQUE.equalsIgnoreCase(constraint)) {
				throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
			}
			if (NICKNAME_UNIQUE.equalsIgnoreCase(constraint)) {
				throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
			}
			if (PROVIDER_UNIQUE.equalsIgnoreCase(constraint)) {
				throw new BusinessException(ErrorCode.SIGNUP_TOKEN_INVALID);
			}
			throw e;
		}
	}

	// 에러 메시지 문자열이 아니라 Hibernate가 DB 에러 필드에서 꺼낸 제약 이름을 쓴다 (메시지 형식·로케일과 무관)
	private static String violatedConstraintName(DataIntegrityViolationException e) {
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation) {
				return violation.getConstraintName();
			}
		}
		return null;
	}

}
