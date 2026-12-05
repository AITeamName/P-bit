// 서버 주소 설정 (.env의 VITE_API_BASE_URL)
import { resolveServerUrls } from './serverUrl.ts' // 주소 검사와 계산

// window.location.origin: 지금 화면을 연 서버 (.env에 경로만 적은 경우의 기준)
const urls = resolveServerUrls(import.meta.env.VITE_API_BASE_URL, window.location.origin)

export const API_BASE_URL = urls.apiBaseUrl
export const GOOGLE_LOGIN_URL = urls.googleLoginUrl
