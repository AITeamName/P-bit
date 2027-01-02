// 서버 통신 공통 도구 (모든 화면이 이 도구로 서버에 요청)
// 공통 헤더, 로그인 토큰, 오류 변환, 토큰 만료 시 재발급 후 재시도, 쓸 수 없는 토큰이면 로그인 해제
import { ApiError, NETWORK_ERROR, toApiError } from './errors.ts'
import { clearLogoutPending, isLogoutPending, markLogoutPending } from './logoutPending.ts'

// 도구 생성 설정
export type ClientOptions = {
  baseUrl: string // 서버 주소
  language: string // 화면 언어 (요청마다 Accept-Language로 전송)
  fetchFn?: typeof fetch // 요청 전송 함수 (테스트에서 가짜 함수를 넣는 용도)
  onAuthFailure?: () => void // 로그인이 완전히 풀렸을 때 호출할 함수
}

// 요청별 옵션
export type RequestOptions = {
  method?: 'GET' | 'POST'
  query?: Record<string, string | number | boolean | undefined> // 주소 뒤 ?a=1&b=2 값
  body?: unknown // 서버로 보낼 내용 (JSON으로 변환)
  auth?: boolean // false면 로그인 토큰을 붙이지 않음 (로그인 요청 등)
  idempotent?: boolean // true면 중복 처리 방지 번호(Idempotency-Key) 추가
}

// { a: 1, b: undefined } -> "?a=1" (undefined 값은 제외)
function toQuery(query: RequestOptions['query']): string {
  if (!query) return ''
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined) params.set(key, String(value))
  }
  const text = params.toString()
  return text ? `?${text}` : ''
}

// 로그아웃을 기다리는 최대 시간 (서버가 응답하지 않아도 이 시간이 지나면 화면은 로그아웃)
const LOGOUT_TIMEOUT_MS = 10_000

export function createApiClient(options: ClientOptions) {
  // 서버 주소 끝의 / 제거 (주소 + /경로 이어 붙일 때 // 방지)
  const base = options.baseUrl.replace(/\/+$/, '')
  // 필요한 기본값: fetchFn을 안 넘기면 브라우저의 실제 fetch 사용
  const fetchFn = options.fetchFn ?? globalThis.fetch.bind(globalThis)

  // 로그인 통행증(액세스 토큰): 보안을 위해 브라우저 메모리에만 보관 (새로고침하면 사라짐)
  let accessToken: string | null = null
  // 진행 중인 토큰 재발급 작업 (동시에 여러 번 재발급하지 않기 위한 자리)
  let refreshing: Promise<void> | null = null
  // 가장 최근 재발급 요청을 중단하는 도구 (로그아웃 시간이 초과됐을 때 사용)
  let refreshAbort: AbortController | null = null
  // 진행 중인 서버 로그아웃 작업 (동시에 여러 번 보내지 않기 위한 자리)
  let loggingOut: Promise<void> | null = null

  // 서버에 요청 한 번 전송 (signal: 요청을 중간에 끊는 신호, 끊기면 서버에 닿지 못한 것과 같은 오류)
  async function send(path: string, opts: RequestOptions, idempotencyKey?: string, signal?: AbortSignal): Promise<Response> {
    const hasBody = opts.body !== undefined
    // 모든 요청의 공통 헤더: 웹에서 온 요청 표시, JSON 응답 요청, 화면 언어
    const headers = new Headers({ 'X-Client-Channel': 'WEB', Accept: 'application/json', 'Accept-Language': options.language })
    if (hasBody) headers.set('Content-Type', 'application/json') // 보내는 내용이 JSON이라는 표시
    if (idempotencyKey) headers.set('Idempotency-Key', idempotencyKey)
    // auth를 false로 명시한 요청만 토큰 생략 (기본은 토큰이 있으면 붙임)
    if (opts.auth !== false && accessToken) headers.set('Authorization', `Bearer ${accessToken}`)

    try {
      return await fetchFn(`${base}${path}${toQuery(opts.query)}`, {
        // 참고: get/post가 항상 method를 넘겨서 이 기본값(GET)은 실제로 쓰이지 않음
        method: opts.method ?? 'GET',
        headers,
        body: hasBody ? JSON.stringify(opts.body) : undefined,
        credentials: 'include', // 쿠키(재발급용 refresh 쿠키) 함께 전송
        signal,
      })
    } catch {
      // 서버에 닿지 못한 경우 (인터넷 끊김 등), 서버 문구가 없어서 userMessage는 null
      throw new ApiError({
        status: 0,
        code: NETWORK_ERROR,
        userMessage: null,
        retryable: true,
        requestId: null,
        fieldErrors: [],
        fallback: null,
      })
    }
  }

  // 재발급 한 번만 전송 (Refresh Token은 사용할 때마다 교체되어 동시에 여러 번 보내면 실패)
  // 이미 진행 중이면 새로 시작하지 않고 같은 작업을 함께 기다림
  function refreshSession(): Promise<void> {
    if (!refreshing) {
      const abort = new AbortController()
      refreshAbort = abort
      refreshing = (async () => {
        const res = await send('/auth/refresh', { method: 'POST', auth: false }, undefined, abort.signal)
        if (!res.ok) throw await toApiError(res)
        const data = (await res.json()) as { accessToken: string }
        accessToken = data.accessToken // 새 토큰을 메모리에 저장
      })().finally(() => {
        refreshing = null // 성공이든 실패든 끝나면 자리를 비워 다음 재발급 허용
      })
    }
    return refreshing
  }

  // 로그아웃: 토큰을 지우고 서버에 refresh 쿠키 폐기 요청 (액세스 토큰 없이 호출, 서버는 항상 204)
  // 재발급을 기다리는 시간까지 합쳐 LOGOUT_TIMEOUT_MS 안에 끝남
  // 서버에 닿지 못하거나 시간이 지나도 오류를 던지지 않음 (화면은 결과와 상관없이 로그아웃 상태가 됨, 원인은 콘솔에 남김)
  // 실패하면 표시가 남아, 앱을 다시 열 때 로그인 복구 대신 로그아웃을 다시 요청 (stores/auth.tsx)
  function logout(): Promise<void> {
    if (!loggingOut) {
      const timeout = AbortSignal.timeout(LOGOUT_TIMEOUT_MS)
      markLogoutPending() // 응답을 기다리는 동안 새로고침해도 로그아웃이 유지되게 요청 전에 표시
      loggingOut = (async () => {
        // 재발급이 진행 중이면 끝난 뒤 로그아웃 (늦게 온 재발급 응답이 쿠키와 토큰을 되살리는 문제 방지)
        // 재발급 실패는 재발급을 요청한 쪽이 처리하므로 여기서는 무시
        if (refreshing) {
          // 시간이 지나면 기다리던 재발급도 중단 (그 뒤에 새로 시작한 재발급은 건드리지 않게 지금 것을 기억)
          const running = refreshAbort
          timeout.addEventListener('abort', () => running?.abort())
          await refreshing.catch(() => {})
        }
        accessToken = null
        const res = await send('/auth/logout', { method: 'POST', auth: false }, undefined, timeout)
        // 204만 성공 (테스트 서버가 깨어나는 동안에는 API 응답 대신 안내 화면이 올 수 있음)
        if (res.status !== 204) throw await toApiError(res)
        clearLogoutPending() // 서버가 쿠키를 지웠으므로 다시 요청할 필요 없음
      })()
        .catch((error: unknown) => {
          console.error('서버 로그아웃에 실패해 refresh 쿠키가 남아 있을 수 있습니다', error)
        })
        .finally(() => {
          loggingOut = null
        })
    }
    return loggingOut
  }

  // 로그인이 완전히 풀렸을 때: 토큰 삭제 후 알림
  function endSession() {
    accessToken = null
    options.onAuthFailure?.() // 등록된 함수가 있으면 실행 (로그인 화면으로 이동 등)
  }

  // 요청 전송과 결과 반환 (토큰이 만료됐으면 재발급 후 한 번 재시도)
  // 참고: get/post가 항상 opts를 넘겨서 아래 기본값 {}는 실제로 쓰이지 않음
  async function request<T>(path: string, opts: RequestOptions = {}): Promise<T> {
    // 중복 처리 방지 번호: 요청당 한 번만 생성, 재시도에도 같은 번호 사용
    const idempotencyKey = opts.idempotent ? crypto.randomUUID() : undefined
    let sentToken = accessToken // 이 요청에 사용한 토큰 기억
    let res = await send(path, opts, idempotencyKey)

    // 401(인증 실패)이면서 로그인 토큰을 쓰는 요청이면 오류 코드 확인, 만료일 때만 재발급
    if (res.status === 401 && opts.auth !== false) {
      const failure = await toApiError(res.clone()) // 응답은 한 번만 읽을 수 있어 복사본으로 읽음
      if (failure.code === 'TOKEN_EXPIRED') {
        // 이 요청이 나간 뒤 다른 요청이 이미 재발급했다면 재발급 생략, 현재 토큰으로 재시도
        // (토큰이 그대로일 때만 직접 재발급)
        if (accessToken === sentToken) {
          try {
            await refreshSession()
          } catch (e) {
            // 재발급마저 401로 실패: 로그인이 완전히 풀림
            if (e instanceof ApiError && e.status === 401) endSession()
            throw e
          }
        }
        sentToken = accessToken // 아래 로그인 해제 판단은 재전송에 쓴 토큰 기준
        res = await send(path, opts, idempotencyKey) // 새 토큰으로 같은 요청 재전송
      }
    }

    if (!res.ok) {
      const error = await toApiError(res) // 실패 응답은 ApiError로 변환해 던짐
      // 토큰이 없거나 위조됐거나 회원이 없는 경우: 재발급 없이 로그인 해제
      // 그사이 토큰이 바뀌었으면 (다시 로그인 등) 지난 토큰에 대한 응답이라 현재 로그인은 유지
      if (error.code === 'TOKEN_INVALID' && opts.auth !== false && accessToken === sentToken) {
        // refresh 쿠키가 남아 있으면 새로고침 때 다시 로그인되므로 서버에서도 로그아웃
        // 끝난 뒤에 알림 (먼저 알리면 새로 로그인한 쿠키를 늦게 온 로그아웃 응답이 지울 수 있음)
        await logout()
        if (accessToken === null) endSession()
      }
      throw error
    }
    if (res.status === 204) return undefined as T // 204: 성공, 돌려줄 내용 없음
    return (await res.json()) as T
  }

  // 밖에서 쓰는 기능
  return {
    // 기본값 {}: 호출하는 쪽이 옵션을 생략할 수 있게 함
    get: <T>(path: string, opts: Omit<RequestOptions, 'method' | 'body'> = {}) =>
      request<T>(path, { ...opts, method: 'GET' }),
    post: <T>(path: string, body?: unknown, opts: Omit<RequestOptions, 'method' | 'body'> = {}) =>
      request<T>(path, { ...opts, method: 'POST', body }),
    refreshSession, // 앱 시작 때 로그인 상태 복구용
    logout, // 사용자가 로그아웃할 때, 앱 시작 때 끝나지 않은 로그아웃을 다시 요청할 때
    isLogoutPending, // 지난 서버 로그아웃이 끝나지 않았는지
    // 새로 로그인했을 때 (refresh 쿠키도 새것으로 바뀌었으므로 지난 로그아웃 표시를 지움)
    setAccessToken: (token: string) => {
      clearLogoutPending()
      accessToken = token
    },
    clearAccessToken: () => {
      accessToken = null
    },
  }
}
