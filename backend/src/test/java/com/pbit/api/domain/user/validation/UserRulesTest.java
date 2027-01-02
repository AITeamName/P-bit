package com.pbit.api.domain.user.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// FE(JS \s)와 같은 결과가 나오도록 유니코드 공백도 거부하는지 확인한다
class UserRulesTest {

	private static final String IDEOGRAPHIC_SPACE = "　"; // 전각 공백
	private static final String NBSP = " ";

	@ParameterizedTest
	@ValueSource(strings = {IDEOGRAPHIC_SPACE + "도현", "도현" + IDEOGRAPHIC_SPACE, NBSP + "도현", "도현" + NBSP, " 도현", "도현 "})
	void 닉네임_앞뒤에_유니코드_공백이_있으면_거부한다(String nickname) {
		assertThat(matches(UserRules.NICKNAME_PATTERN, nickname)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"도현", "도 현", "Do Hyun"})
	void 닉네임_가운데_공백은_허용한다(String nickname) {
		assertThat(matches(UserRules.NICKNAME_PATTERN, nickname)).isTrue();
	}

	@Test
	void 자모가_나뉜_닉네임은_완성된_글자로_합친다() {
		String decomposed = Normalizer.normalize("도현", Normalizer.Form.NFD);

		assertThat(decomposed).isNotEqualTo("도현");
		assertThat(UserRules.normalizeNickname(decomposed)).isEqualTo("도현");
	}

	@Test
	void 자모가_나뉜_닉네임도_합친_글자_수로_센다() {
		assertThat(UserRules.isValidNickname(Normalizer.normalize("현".repeat(20), Normalizer.Form.NFD))).isTrue();
		assertThat(UserRules.isValidNickname(Normalizer.normalize("현".repeat(21), Normalizer.Form.NFD))).isFalse();
		// 합치면 1자
		assertThat(UserRules.isValidNickname(Normalizer.normalize("현", Normalizer.Form.NFD))).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"\u200B도현", "도\u200B현", "도현\u200B", "\uFEFF도현", "도\uFEFF현", "도현\uFEFF",
		"도\u0000현", "도\t현", "도현\n"})
	void 보이지_않는_서식_제어_문자가_있으면_거부한다(String nickname) {
		assertThat(UserRules.isValidNickname(nickname)).isFalse();
	}

	// 한글 채움 문자, 점자 빈칸, 결합 문자 연결자, 이체자 선택 문자 등. 한 글자씩 "도현" 사이에 넣는다
	@ParameterizedTest
	@ValueSource(strings = {"\u034F", "\u115F", "\u1160", "\u17B4", "\u17B5", "\u180B", "\u180F", "\u2800", "\u3164",
		"\uFE00", "\uFE0E", "\uFE0F", "\uFFA0", "\uDB40\uDD00", "\uDB40\uDDEF"})
	void 서식_제어_문자가_아니어도_보이지_않는_문자가_있으면_거부한다(String invisible) {
		assertThat(UserRules.isValidNickname("도" + invisible + "현")).isFalse();
		assertThat(UserRules.isValidNickname(invisible + "도현")).isFalse();
		assertThat(UserRules.isValidNickname("도현" + invisible)).isFalse();
		assertThat(UserRules.isValidNickname(invisible.repeat(2))).isFalse();
	}

	// U+2764 U+FE0F: 휴대폰에서 입력한 빨간 하트
	@ParameterizedTest
	@ValueSource(strings = {"도현\u2764\uFE0F", "\u2764\uFE0F도현", "\u2764\uFE0F\u2764\uFE0F", "👍🏻👍🏻", "🇰🇷🇰🇷", "ㅎㅎ"})
	void 이모지와_자모_닉네임은_허용한다(String nickname) {
		assertThat(UserRules.isValidNickname(nickname)).isTrue();
	}

	@Test
	void 이모지_선택_문자는_이모지_뒤에_한_번만_허용한다() {
		assertThat(UserRules.isValidNickname("도현\u2764\uFE0F\uFE0F")).isFalse();
	}

	@Test
	void 이모지_하나는_1자로_센다() {
		assertThat(UserRules.isValidNickname("😀")).isFalse();
		assertThat(UserRules.isValidNickname("😀".repeat(2))).isTrue();
		assertThat(UserRules.isValidNickname("😀".repeat(20))).isTrue();
		assertThat(UserRules.isValidNickname("😀".repeat(21))).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"a" + IDEOGRAPHIC_SPACE + "b@example.com", NBSP + "a@example.com", "a@example.com" + NBSP})
	void 이메일에_유니코드_공백이_있으면_거부한다(String email) {
		assertThat(matches(UserRules.EMAIL_PATTERN, email)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"P@ssw0rd" + IDEOGRAPHIC_SPACE, "P@ss" + NBSP + "w0rd", IDEOGRAPHIC_SPACE + "P@ssw0rd!"})
	void 비밀번호에_유니코드_공백이_있으면_거부한다(String password) {
		assertThat(matches(UserRules.PASSWORD_PATTERN, password)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"P@ssw" + "٠" + "rd!", "Password!" + "１"}) // 아랍 숫자 0, 전각 숫자 1만 있는 경우
	void 비밀번호_숫자는_ASCII_숫자만_인정한다(String password) {
		assertThat(matches(UserRules.PASSWORD_PATTERN, password)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"P@ssw0rd!", "abc123!@#"})
	void 규칙에_맞는_비밀번호는_통과한다(String password) {
		assertThat(matches(UserRules.PASSWORD_PATTERN, password)).isTrue();
	}

	// Bean Validation @Pattern과 같은 방식(전체 일치)으로 검사한다
	private static boolean matches(String regex, String value) {
		return Pattern.compile(regex).matcher(value).matches();
	}

}
