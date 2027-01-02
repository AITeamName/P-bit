// 회원가입 입력 규칙 (서버 UserRules와 같은 규칙. 한쪽을 바꾸면 다른 쪽도 함께 바꿀 것)
import type { MessageKey } from '../i18n/messages.ts'
import type { TermsAgreedState } from './TermsPage.tsx'

// 공백 없이 local@domain.tld
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const EMAIL_MAX = 255
// 8~20자, 영문·숫자·특수문자 각 1개 이상, 공백 불가
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*[0-9])(?=.*[^A-Za-z0-9\s])\S{8,20}$/
// 앞뒤 공백 불가, 보이지 않는 서식 문자(Cf)·제어 문자(Cc) 불가
const NICKNAME_PATTERN = /^(?!.*[\p{Cf}\p{Cc}])\S(.*\S)?$/u
const NICKNAME_MIN = 2
const NICKNAME_MAX = 20

// 약관 화면이 넘긴 값인지 확인 (주소 직접 입력·새로고침이면 없음)
export function readAgreedState(state: unknown): TermsAgreedState | null {
  if (typeof state !== 'object' || state === null) return null
  const agreements = (state as { agreements?: unknown }).agreements
  return Array.isArray(agreements) ? (state as TermsAgreedState) : null
}

// 아래 함수들은 규칙에 맞으면 null, 아니면 화면에 보여 줄 문구 키를 반환

export function checkEmailFormat(email: string): MessageKey | null {
  return email.length <= EMAIL_MAX && EMAIL_PATTERN.test(email) ? null : 'signup.emailInvalid'
}

export function checkNicknameFormat(nickname: string): MessageKey | null {
  // 서버처럼 NFC로 합친 뒤 코드 포인트로 셈 (자모가 나뉜 한글도 한 글자, 이모지 하나도 1자)
  const normalized = nickname.normalize('NFC')
  const length = [...normalized].length
  const lengthOk = length >= NICKNAME_MIN && length <= NICKNAME_MAX
  return lengthOk && NICKNAME_PATTERN.test(normalized) ? null : 'signup.nicknameInvalid'
}

export function checkPasswordFormat(password: string): MessageKey | null {
  return PASSWORD_PATTERN.test(password) ? null : 'signup.passwordInvalid'
}

export function checkPasswordConfirm(password: string, passwordConfirm: string): MessageKey | null {
  return password === passwordConfirm ? null : 'signup.passwordMismatch'
}
