// 회원가입 입력 규칙 (서버 UserRules와 같은 규칙, 닉네임 길이는 시안 기준 2~20자)
// 서버 닉네임 길이는 KAN-111에서 2~20자로 바뀜. 그전까지 11~20자는 서버가 거절하고, 그 문구를 화면에 그대로 보여 줌
import type { MessageKey } from '../i18n/messages.ts'
import type { TermsAgreedState } from './TermsPage.tsx'

// 공백 없이 local@domain.tld
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const EMAIL_MAX = 255
// 8~20자, 영문·숫자·특수문자 각 1개 이상, 공백 불가
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*[0-9])(?=.*[^A-Za-z0-9\s])\S{8,20}$/
// 앞뒤 공백 불가
const NICKNAME_PATTERN = /^\S(.*\S)?$/
const NICKNAME_MIN = 2
const NICKNAME_MAX = 20

// 약관 화면이 넘긴 값인지 확인 (주소를 직접 입력하면 없음, 새로고침하면 브라우저 방문 기록에 남아 있어 그대로 있음)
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
  const lengthOk = nickname.length >= NICKNAME_MIN && nickname.length <= NICKNAME_MAX
  return lengthOk && NICKNAME_PATTERN.test(nickname) ? null : 'signup.nicknameInvalid'
}

export function checkPasswordFormat(password: string): MessageKey | null {
  return PASSWORD_PATTERN.test(password) ? null : 'signup.passwordInvalid'
}

export function checkPasswordConfirm(password: string, passwordConfirm: string): MessageKey | null {
  return password === passwordConfirm ? null : 'signup.passwordMismatch'
}
