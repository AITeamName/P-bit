// 회원가입 화면 (WEB-JOIN-02, 입력 검증 상태 WEB-JOIN-02-E)
// 칸에서 포커스가 빠지면 검사하고, 이메일·닉네임은 서버에 중복 확인
// 모든 칸이 유효해야 [가입하기] 활성화, 가입 성공 시 자동 로그인 후 온보딩으로 이동
import { useRef, useState } from 'react'
import type { SubmitEvent } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'
import { ApiError, getUserMessage } from '../api'
import { isEmailAvailable, isNicknameAvailable, signup } from '../api/auth.ts'
import { Button, Header, TextField } from '../components'
import Text from '../i18n/Text.tsx'
import { t } from '../i18n/messages.ts'
import { useAuth } from '../stores/authContext.ts'
import { checkEmailFormat, checkNicknameFormat, checkPasswordConfirm, checkPasswordFormat } from './signupRules.ts'
import type { TermsAgreedState } from './TermsPage.tsx'
import './SignupPage.css'

type FieldName = 'email' | 'nickname' | 'password' | 'passwordConfirm'

// 칸별 검사 상태
//  idle: 아직 검사 전 (입력 중이거나 비어 있음)
//  checking: 서버에 중복 확인 중
//  valid: 사용 가능 (message가 있으면 초록 안내 문구)
//  invalid: 사용 불가 (빨간 오류 문구)
type FieldState =
  | { status: 'idle' }
  | { status: 'checking' }
  | { status: 'valid'; message?: string }
  | { status: 'invalid'; message: string }

const IDLE: FieldState = { status: 'idle' }
const FIELDS: FieldName[] = ['email', 'nickname', 'password', 'passwordConfirm']

// 약관 화면이 넘긴 값인지 확인 (주소 직접 입력·새로고침이면 없음)
function readAgreedState(state: unknown): TermsAgreedState | null {
  if (typeof state !== 'object' || state === null) return null
  const agreements = (state as { agreements?: unknown }).agreements
  return Array.isArray(agreements) ? (state as TermsAgreedState) : null
}

export default function SignupPage() {
  const location = useLocation()
  const navigate = useNavigate()
  const { status, signIn } = useAuth() // status: 앱 시작 시 로그인 확인 상태 (확인이 끝나기 전에 가입하면 시작 확인 결과가 새 세션을 덮어씀)
  const agreed = readAgreedState(location.state)

  const [values, setValues] = useState<Record<FieldName, string>>({ email: '', nickname: '', password: '', passwordConfirm: '' })
  const [fields, setFields] = useState<Record<FieldName, FieldState>>({
    email: IDLE,
    nickname: IDLE,
    password: IDLE,
    passwordConfirm: IDLE,
  })
  const [submitting, setSubmitting] = useState(false)
  const [formError, setFormError] = useState<string | null>(null) // 칸에 해당하지 않는 서버 오류
  // 가장 최근 입력값 (중복 확인 응답이 도착했을 때 그사이 값이 바뀌었으면 결과를 버리기 위함)
  const latest = useRef(values)

  // 약관 동의 없이 들어오면 약관 화면으로 (뒤로 가기로 이 화면에 다시 오지 않게 replace)
  if (!agreed) return <Navigate to="/join/terms" replace />

  function setField(name: FieldName, state: FieldState) {
    setFields((prev) => ({ ...prev, [name]: state }))
  }

  // 서버 오류를 칸 문구로 표시 (입력 칸별 오류가 있으면 그 문구, 없으면 서버 문구 또는 기본 문구)
  function invalidFromError(name: FieldName, error: unknown): FieldState {
    const reason = error instanceof ApiError ? error.fieldErrors.find((f) => f.field === name)?.reason : undefined
    return { status: 'invalid', message: reason ?? getUserMessage(error, t('error.fallback')) }
  }

  // 이메일·닉네임: 형식 검사 후 서버에 중복 확인
  async function checkAvailability(name: 'email' | 'nickname') {
    const value = values[name]
    if (value === '') return setField(name, IDLE) // 비어 있으면 검사하지 않음
    const formatError = name === 'email' ? checkEmailFormat(value) : checkNicknameFormat(value)
    if (formatError) return setField(name, { status: 'invalid', message: t(formatError) })

    setField(name, { status: 'checking' })
    try {
      const available = name === 'email' ? await isEmailAvailable(value) : await isNicknameAvailable(value)
      if (latest.current[name] !== value) return // 확인하는 사이 입력이 바뀜
      if (available) {
        setField(name, { status: 'valid', message: t(name === 'email' ? 'signup.emailAvailable' : 'signup.nicknameAvailable') })
      } else {
        setField(name, { status: 'invalid', message: t(name === 'email' ? 'signup.emailDuplicated' : 'signup.nicknameDuplicated') })
      }
    } catch (error) {
      if (latest.current[name] !== value) return
      setField(name, invalidFromError(name, error))
    }
  }

  // 비밀번호·비밀번호 확인 검사 결과 (비어 있으면 검사 전)
  function passwordState(password: string): FieldState {
    if (password === '') return IDLE
    const error = checkPasswordFormat(password)
    return error ? { status: 'invalid', message: t(error) } : { status: 'valid' }
  }
  function confirmState(password: string, passwordConfirm: string): FieldState {
    if (passwordConfirm === '') return IDLE
    const error = checkPasswordConfirm(password, passwordConfirm)
    return error ? { status: 'invalid', message: t(error) } : { status: 'valid' }
  }

  // 포커스가 빠질 때 검사
  function handleBlur(name: FieldName) {
    if (name === 'email' || name === 'nickname') {
      void checkAvailability(name)
    } else if (name === 'password') {
      setField('password', passwordState(values.password))
      // 확인 칸을 이미 입력했으면 바뀐 비밀번호와 다시 비교
      setField('passwordConfirm', confirmState(values.password, values.passwordConfirm))
    } else {
      setField('passwordConfirm', confirmState(values.password, values.passwordConfirm))
    }
  }

  // 입력할 때: 값 저장, 이전 검사 결과는 지움
  // 비밀번호 두 칸은 서버 확인이 없어 입력 중에도 바로 판정 (단, 오류 문구는 이미 오류로 표시된 칸만 갱신)
  function handleChange(name: FieldName, value: string) {
    const next = { ...values, [name]: value }
    latest.current = next
    setValues(next)
    setFormError(null)
    if (name === 'email' || name === 'nickname') {
      setField(name, IDLE)
      return
    }
    setFields((prev) => {
      const password = passwordState(next.password)
      const confirm = confirmState(next.password, next.passwordConfirm)
      // 오류가 이미 보이던 칸은 새 결과를 그대로, 아니면 유효할 때만 반영 (입력 도중 오류 문구가 튀어나오지 않게)
      const pick = (current: FieldState, result: FieldState) =>
        current.status === 'invalid' || result.status === 'valid' ? result : IDLE
      return { ...prev, password: pick(prev.password, password), passwordConfirm: pick(prev.passwordConfirm, confirm) }
    })
  }

  const allValid = FIELDS.every((name) => fields[name].status === 'valid')

  async function handleSubmit(e: SubmitEvent<HTMLFormElement>) {
    e.preventDefault()
    if (!allValid || submitting || !agreed || status === 'loading') return
    setSubmitting(true)
    setFormError(null)
    try {
      const res = await signup({ ...values, agreements: agreed.agreements })
      signIn({ userId: res.userId, accessToken: res.accessToken, onboardingCompleted: res.onboardingCompleted })
      // 온보딩을 마친 회원의 이동 경로는 미정이라 이동하지 않음 (로그인 화면과 같음, 가입 직후는 항상 미완료)
      if (!res.onboardingCompleted) navigate('/onboarding', { replace: true })
    } catch (error) {
      handleSignupError(error)
    } finally {
      setSubmitting(false)
    }
  }

  // 가입 실패: 해당 칸에 문구 표시, 칸이 없는 오류는 버튼 위에 표시
  function handleSignupError(error: unknown) {
    const code = error instanceof ApiError ? error.code : null
    if (code === 'REQUIRED_TERMS_NOT_AGREED') {
      // 그사이 필수 약관이 바뀐 경우: 약관 화면에서 다시 동의
      navigate('/join/terms', { replace: true })
      return
    }
    const target: FieldName | null =
      code === 'EMAIL_DUPLICATED' ? 'email' : code === 'NICKNAME_DUPLICATED' ? 'nickname' : code === 'PASSWORD_MISMATCH' ? 'passwordConfirm' : null
    if (target) {
      setField(target, { status: 'invalid', message: getUserMessage(error, t('error.fallback')) })
      return
    }
    // 입력 검증 실패: 서버가 알려 준 칸마다 문구 표시
    const fieldErrors = error instanceof ApiError ? error.fieldErrors.filter((f) => FIELDS.includes(f.field as FieldName)) : []
    if (fieldErrors.length > 0) {
      setFields((prev) => {
        const next = { ...prev }
        for (const f of fieldErrors) next[f.field as FieldName] = { status: 'invalid', message: f.reason }
        return next
      })
      return
    }
    setFormError(getUserMessage(error, t('error.fallback')))
  }

  // TextField에 넘길 상태와 문구
  function fieldProps(name: FieldName) {
    const state = fields[name]
    return {
      id: name,
      value: values[name],
      onChange: (e: { target: { value: string } }) => handleChange(name, e.target.value),
      onBlur: () => handleBlur(name),
      loading: state.status === 'checking',
      status: state.status === 'valid' && state.message ? ('success' as const) : state.status === 'invalid' ? ('error' as const) : undefined,
      message: state.status === 'valid' || state.status === 'invalid' ? state.message : undefined,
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
            <div className="signup-fields">
              <TextField type="email" label={t('signup.email')} placeholder={t('signup.emailPlaceholder')} autoComplete="email" {...fieldProps('email')} />
              <TextField label={t('signup.nickname')} placeholder={t('signup.nicknamePlaceholder')} autoComplete="nickname" {...fieldProps('nickname')} />
              <TextField
                type="password"
                label={t('signup.password')}
                placeholder={t('signup.passwordPlaceholder')}
                autoComplete="new-password"
                {...fieldProps('password')}
              />
              <TextField
                type="password"
                label={t('signup.passwordConfirm')}
                placeholder={t('signup.passwordConfirmPlaceholder')}
                autoComplete="new-password"
                {...fieldProps('passwordConfirm')}
              />
            </div>
          </div>
          <div className="signup-actions">
            {formError && (
              <p className="signup-error" role="alert">
                {formError}
              </p>
            )}
            {/* 모든 칸이 유효할 때만 누를 수 있음, 요청 중에는 스피너를 보여 주고 다시 누를 수 없음 */}
            <Button type="submit" className="signup-submit" disabled={!allValid} loading={submitting || status === 'loading'}>
              <Text id="signup.submit" />
            </Button>
          </div>
        </form>
      </main>
    </div>
  )
}
