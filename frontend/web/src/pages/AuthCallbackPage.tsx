// Google 로그인 후 돌아오는 화면 (/auth/callback?code=...)
// 주소의 code를 서버에 보내 로그인을 마치고 온보딩으로 이동, 실패하면 로그인 화면에서 배너로 안내
// 전용 시안이 없어서 처리하는 동안 머리말과 스피너만 표시
import { useEffect } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { getUserMessage } from '../api'
import { exchangeOAuthCode } from '../api/auth.ts'
import type { LoginResponse } from '../api/auth.ts'
import { Header, Spinner } from '../components'
import { t } from '../i18n/messages.ts'
import { useAuth } from '../stores/authContext.ts'
import type { LoginErrorState } from './LoginPage.tsx'
import './LoginPage.css' // 화면 배치는 로그인 화면과 같음

// 마지막으로 보낸 code와 그 결과
// code는 한 번만 쓸 수 있어서, 같은 code로 다시 부르면 새로 보내지 않고 진행 중인 결과를 함께 씀
// (개발 모드의 StrictMode는 효과를 두 번 실행함)
let lastExchange: { code: string; result: Promise<LoginResponse> } | null = null

function exchangeOnce(code: string): Promise<LoginResponse> {
  if (lastExchange?.code !== code) lastExchange = { code, result: exchangeOAuthCode(code) }
  return lastExchange.result
}

export default function AuthCallbackPage() {
  const { status, signIn } = useAuth()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const code = searchParams.get('code')
  // 시작 로그인 확인이 끝난 뒤에 교환 (확인 결과가 늦게 도착해 새 세션을 덮어쓰는 문제 방지)
  const ready = status !== 'loading'

  useEffect(() => {
    if (!ready) return
    // 주소를 직접 입력한 경우 등: 처리할 code가 없음
    if (!code) {
      navigate('/login', { replace: true })
      return
    }
    const check = { cancelled: false } // 화면을 떠난 뒤 도착한 결과를 버리기 위한 표시
    // 이동은 모두 replace: 다 쓴 code가 주소와 뒤로 가기 기록에 남지 않음
    exchangeOnce(code)
      .then((res) => {
        if (check.cancelled) return
        signIn({ userId: res.userId, accessToken: res.accessToken, onboardingCompleted: res.onboardingCompleted })
        // 온보딩을 마친 회원도 임시로 온보딩으로 이동 (시안은 탭을 닫고 익스텐션으로 전환, 익스텐션이 생기면 변경)
        navigate('/onboarding', { replace: true })
      })
      .catch((error: unknown) => {
        if (check.cancelled) return
        const state: LoginErrorState = { loginError: getUserMessage(error, t('login.oauthFailed')) }
        navigate('/login', { replace: true, state })
      })
    return () => {
      check.cancelled = true
    }
  }, [ready, code, signIn, navigate])

  return (
    <div className="auth-page">
      <Header />
      <main className="auth-main" aria-busy="true">
        <Spinner tone="on-light" />
      </main>
    </div>
  )
}
