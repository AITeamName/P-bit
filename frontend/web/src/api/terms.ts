// 약관 API (로그인 전에 쓰는 화면이라 토큰을 붙이지 않음)
import { api } from './index.ts'

// 약관 코드 (서버 TermCode, 서버가 새 코드를 추가할 수 있어 문자열로 받음)
export type TermCode = string

// 약관 목록 한 항목 (GET /terms)
export type TermSummary = {
  termCode: TermCode
  title: string
  version: string
  required: boolean
}

// 약관 상세 (GET /terms/{termCode}), content는 마크다운
export type TermDetail = TermSummary & {
  content: string
  effectiveAt: string
}

// 가입 요청에 넣는 약관별 동의 여부 (POST /auth/signup, /auth/oauth/signup의 agreements)
export type Agreement = {
  termCode: TermCode
  agreed: boolean
}

// 현재 시행 중인 약관 목록
export function getTerms(): Promise<TermSummary[]> {
  return api.get<TermSummary[]>('/terms', { auth: false })
}

// 약관 상세 (전문)
export function getTerm(termCode: TermCode): Promise<TermDetail> {
  return api.get<TermDetail>(`/terms/${encodeURIComponent(termCode)}`, { auth: false })
}
