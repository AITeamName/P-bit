package com.pbit.api.domain.user.validation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

// 회원 입력 규칙. 중복 확인 API와 회원가입 API가 같은 규칙을 쓴다 (FE와 동일, 연동 기록 3.2)
public final class UserRules {

	// (?U): \s·\S가 ASCII 공백뿐 아니라 전각 공백(U+3000)·NBSP 등 유니코드 공백도 인식하게 한다 (JS의 \s와 같은 결과).
	// (?U)를 켜면 \d도 유니코드 숫자가 되므로 숫자는 [0-9]로 쓴다.

	// 공백 없이 local@domain.tld
	public static final String EMAIL_PATTERN = "(?U)^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$";
	public static final int EMAIL_MAX = 255;

	// 8~20자, 영문·숫자·특수문자 각 1개 이상, 공백 불가
	public static final String PASSWORD_PATTERN = "(?U)^(?=.*[A-Za-z])(?=.*[0-9])(?=.*[^A-Za-z0-9\\s])\\S{8,20}$";

	// 앞뒤 공백 불가, 보이지 않는 서식(Cf)·제어(Cc) 문자는 위치와 상관없이 불가 (예: U+200B, U+FEFF)
	public static final String NICKNAME_PATTERN = "(?U)^(?!.*[\\p{Cf}\\p{Cc}])\\S(.*\\S)?$";
	public static final int NICKNAME_MIN = 2;
	public static final int NICKNAME_MAX = 20;
	private static final Pattern NICKNAME_REGEX = Pattern.compile(NICKNAME_PATTERN);

	// 길이 문구는 여기서만 만든다. 에러 문구와 Swagger 설명이 같이 쓴다
	private static final String NICKNAME_LENGTH_TEXT = NICKNAME_MIN + "~" + NICKNAME_MAX + "자";
	public static final String NICKNAME_DESCRIPTION = NICKNAME_LENGTH_TEXT + ", 앞뒤 공백·보이지 않는 문자 불가";

	// fieldErrors[].reason 문구 (연동 기록 3.2 예시, 디자인 확정 전)
	public static final String EMAIL_MESSAGE = "올바른 이메일 형식이 아니에요";
	public static final String PASSWORD_MESSAGE = "8~20자 영문, 숫자, 특수문자를 포함해주세요";
	public static final String NICKNAME_MESSAGE = NICKNAME_LENGTH_TEXT + "로 입력해주세요";

	private UserRules() {
	}

	// 대소문자만 다른 이메일은 같은 이메일로 본다. 저장·비교 모두 이 값을 쓴다
	public static String normalizeEmail(String email) {
		return email.toLowerCase(Locale.ROOT);
	}

	// 같은 글자라도 자모가 나뉘어(NFD) 올 수 있어 완성된 글자(NFC)로 합친다. 검증·저장·비교 모두 이 값을 쓴다
	public static String normalizeNickname(String nickname) {
		return Normalizer.normalize(nickname, Normalizer.Form.NFC);
	}

	public static boolean isValidNickname(String nickname) {
		String normalized = normalizeNickname(nickname);
		int length = nicknameLength(normalized);
		return length >= NICKNAME_MIN && length <= NICKNAME_MAX && NICKNAME_REGEX.matcher(normalized).matches();
	}

	// 코드 포인트로 센다. DB VARCHAR(20)과 같은 기준이고, 기본 이모지 하나가 1자다 (UTF-16 길이로는 2자)
	private static int nicknameLength(String nickname) {
		return nickname.codePointCount(0, nickname.length());
	}

}
