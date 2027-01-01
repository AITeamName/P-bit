// Google 신규 가입 닉네임 입력 화면 (WEB-JOIN-02B, /join/nickname?signupToken=...)
// 약관 화면에서 넘어온 동의 결과와 닉네임으로 가입, 이메일은 서버가 Google 계정 정보를 사용
// 닉네임 검사와 문구는 회원가입 화면(WEB-JOIN-02-E)과 같음, 가입 성공 시 자동 로그인 후 온보딩으로 이동
import { useState } from 'react'
import type { KeyboardEvent, SubmitEvent } from 'react'
import { Navigate, useLocation, useNavigate, useSearchParams } from 'react-router'
import { ApiError, getUserMessage } from '../api'
import { isNicknameAvailable, signupWithGoogle } from '../api/auth.ts'
import { Button, Header, TextField } from '../components'
import Text from '../i18n/Text.tsx'
import { t } from '../i18n/messages.ts'
import { useAuth } from '../stores/authContext.ts'
import type { LoginErrorState } from './LoginPage.tsx'
import { checkNicknameFormat, readAgreedState } from './signupRules.ts'
import './SignupPage.css' // 화면 배치는 회원가입 화면과 같음

// 닉네임 검사 상태 (idle: 아직 검사 전, checking: 서버에 중복 확인 중)
type NicknameState = { status: 'idle' } | { status: 'checking' } | { status: 'valid' } | { status: 'invalid'; message: string }

export default function NicknamePage() {
  const location = useLocation()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { status, signIn } = useAuth() // status: 앱 시작 시 로그인 확인 상태 (확인이 끝나기 전에 가입하면 시작 확인 결과가 새 세션을 덮어씀)
  const signupToken = searchParams.get('signupToken') // Google 로그인 후 서버가 준 가입용 값 (10분, 1회용)
  const agreed = readAgreedState(location.state)

  const [nickname, setNickname] = useState('')
  const [check, setCheck] = useState<NicknameState>({ status: 'idle' })
  const [submitting, setSubmitting] = useState(false)
  const [formError, setFormError] = useState<string | null>(null) // 닉네임 칸에 해당하지 않는 서버 오류

  // signupToken이 없으면 가입할 수 없으므로 Google 로그인부터 다시
  if (!signupToken) return <Navigate to="/login" replace />
  // 약관 동의 없이 들어오면 signupToken을 유지한 채 약관 화면으로
  const termsPath = `/join/terms?${new URLSearchParams({ signupToken }).toString()}`
  if (!agreed) return <Navigate to={termsPath} replace />

  // 서버 오류를 닉네임 칸 문구로 표시 (칸 오류가 있으면 그 문구, 없으면 서버 문구 또는 기본 문구)
  function showNicknameError(error: unknown) {
    const reason = error instanceof ApiError ? error.fieldErrors.find((f) => f.field === 'nickname')?.reason : undefined
    setCheck({ status: 'invalid', message: reason ?? getUserMessage(error, t('error.fallback')) })
  }

  // 형식 검사 후 서버에 중복 확인 (확인 중에는 입력이 잠겨서 값이 바뀌지 않음)
  async function checkNickname() {
    if (nickname === '' || check.status === 'checking' || check.status === 'valid') return
    const formatError = checkNicknameFormat(nickname)
    if (formatError) return setCheck({ status: 'invalid', message: t(formatError) })
    setCheck({ status: 'checking' })
    try {
      const available = await isNicknameAvailable(nickname)
      setCheck(available ? { status: 'valid' } : { status: 'invalid', message: t('signup.nicknameDuplicated') })
    } catch (error) {
      showNicknameError(error)
    }
  }

  // Enter: 아직 검사 전이면 중복 확인 (칸이 하나뿐이라 포커스를 옮기지 않고도 확인할 수 있게 함)
  // 이미 유효하면 폼이 제출됨, 한글 조합 중의 Enter는 무시
  function handleKeyDown(e: KeyboardEvent<HTMLInputElement>) {
    if (e.key !== 'Enter' || e.nativeEvent.isComposing || check.status === 'valid') return
    e.preventDefault()
    void checkNickname()
  }

  async function handleSubmit(e: SubmitEvent<HTMLFormElement>) {
    e.preventDefault()
    if (check.status !== 'valid' || submitting || !signupToken || !agreed || status === 'loading') return
    setSubmitting(true)
    setFormError(null)
    try {
      const res = await signupWithGoogle({ signupToken, nickname, agreements: agreed.agreements })
      signIn({ userId: res.userId, accessToken: res.accessToken, onboardingCompleted: res.onboardingCompleted })
      navigate('/onboarding', { replace: true }) // 가입 직후는 항상 온보딩 전
    } catch (error) {
      handleSignupError(error)
    } finally {
      setSubmitting(false)
    }
  }

  function handleSignupError(error: unknown) {
    const code = error instanceof ApiError ? error.code : null
    if (code === 'SIGNUP_TOKEN_INVALID' || code === 'EMAIL_DUPLICATED') {
      // 가입 시간이 지났거나 그사이 같은 이메일로 가입됨: 이 화면에서 고칠 수 없어 로그인 화면에서 안내
      const state: LoginErrorState = { loginError: getUserMessage(error, t('login.oauthFailed')) }
      navigate('/login', { replace: true, state })
    } else if (code === 'REQUIRED_TERMS_NOT_AGREED') {
      navigate(termsPath, { replace: true }) // 그사이 필수 약관이 바뀐 경우: 다시 동의
    } else if (code === 'NICKNAME_DUPLICATED' || (error instanceof ApiError && error.fieldErrors.some((f) => f.field === 'nickname'))) {
      showNicknameError(error)
    } else {
      setFormError(getUserMessage(error, t('error.fallback')))
    }
  }

  return (
    <div className="signup-page">
      <Header />
      <main className="signup-main">
        {/* noValidate: 브라우저 기본 입력 검사 말풍선 끔 (검사는 직접 처리) */}
        <form className="signup-form" onSubmit={handleSubmit} noValidate>
          <div className="signup-top">
            <div className="signup-heading">
              <h1 className="signup-title">
                <Text id="signup.title" />
              </h1>
              <p className="signup-subtitle">
                <Text id="signup.subtitle" />
              </p>
            </div>
            <TextField
              id="nickname"
              label={t('signup.nickname')}
              placeholder={t('signup.nicknamePlaceholder')}
              autoComplete="nickname"
              value={nickname}
              onChange={(e) => {
                setNickname(e.target.value)
                setCheck({ status: 'idle' }) // 값이 바뀌면 이전 검사 결과는 지움
                setFormError(null)
              }}
              onBlur={() => void checkNickname()}
              onKeyDown={handleKeyDown}
              readOnly={submitting} // 가입 요청 중에는 값이 바뀌지 않게 잠금
              loading={check.status === 'checking'}
              status={check.status === 'valid' ? 'success' : check.status === 'invalid' ? 'error' : undefined}
              message={check.status === 'valid' ? t('signup.nicknameAvailable') : check.status === 'invalid' ? check.message : undefined}
            />
          </div>
          <div className="signup-actions">
            {formError && (
              <p className="signup-error" role="alert">
                {formError}
              </p>
            )}
            {/* 닉네임이 유효할 때만 누를 수 있음, 요청 중에는 스피너를 보여 주고 다시 누를 수 없음 */}
            <Button type="submit" className="signup-submit" disabled={check.status !== 'valid'} loading={submitting || status === 'loading'}>
              <Text id="signup.submit" />
            </Button>
          </div>
        </form>
      </main>
    </div>
  )
}
