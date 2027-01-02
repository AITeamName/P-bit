// 로그인·회원가입 API (로그인 전에 쓰는 화면이라 토큰을 붙이지 않음)
import { api } from './index.ts'
import type { Agreement } from './terms.ts'

// 중복 확인 결과 (GET /auth/check-email, /auth/check-nickname)
type AvailabilityResponse = {
  available: boolean // true면 가입에 쓸 수 있음
}

// 로그인 성공 응답 (이메일 로그인, Google 로그인 code 교환)
export type LoginResponse = {
  userId: string
  accessToken: string
  expiresIn: number
  onboardingCompleted: boolean
}

// 회원가입 요청 (POST /auth/signup)
export type SignupRequest = {
  email: string
  password: string
  passwordConfirm: string
  nickname: string
  agreements: Agreement[]
}

// Google 신규 가입 요청 (POST /auth/oauth/signup, 이메일은 서버가 signupToken으로 찾음)
export type GoogleSignupRequest = {
  signupToken: string
  nickname: string
  agreements: Agreement[]
}

// 회원가입 성공 응답 (refresh 토큰은 본문이 아니라 HttpOnly 쿠키로 옴)
export type SignupResponse = {
  userId: string
  accessToken: string
  expiresIn: number
  onboardingCompleted: boolean
}

// 이메일을 가입에 쓸 수 있는지 (대소문자는 구분하지 않음)
export async function isEmailAvailable(email: string): Promise<boolean> {
  const res = await api.get<AvailabilityResponse>('/auth/check-email', { query: { email }, auth: false })
  return res.available
}

// 닉네임을 가입에 쓸 수 있는지
export async function isNicknameAvailable(nickname: string): Promise<boolean> {
  const res = await api.get<AvailabilityResponse>('/auth/check-nickname', { query: { nickname }, auth: false })
  return res.available
}

// 이메일 회원가입 (성공하면 바로 로그인 상태가 됨)
export function signup(request: SignupRequest): Promise<SignupResponse> {
  return api.post<SignupResponse>('/auth/signup', request, { auth: false })
}

// Google 신규 가입 (성공하면 바로 로그인 상태가 됨, 실패하면 같은 signupToken으로 다시 시도할 수 있음)
export function signupWithGoogle(request: GoogleSignupRequest): Promise<SignupResponse> {
  return api.post<SignupResponse>('/auth/oauth/signup', request, { auth: false })
}

// Google 로그인 후 주소로 받은 code를 로그인 정보로 교환 (code는 60초 동안 한 번만 쓸 수 있음)
export function exchangeOAuthCode(code: string): Promise<LoginResponse> {
  return api.post<LoginResponse>('/auth/oauth/exchange', { code }, { auth: false })
}
