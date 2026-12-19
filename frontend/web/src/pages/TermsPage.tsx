// 약관 동의 화면 (WEB-JOIN-01)
// 전체 동의·항목별 동의, 항목별 자세히보기 모달, 필수 약관을 모두 체크해야 [다음으로] 활성화
// [다음으로]: 이메일 가입은 회원가입(/join), Google 가입(주소에 signupToken 있음)은 닉네임 입력(/join/nickname)
import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { getUserMessage } from '../api'
import { getTerms } from '../api/terms.ts'
import type { Agreement, TermCode, TermSummary } from '../api/terms.ts'
import { Button, Checkbox, Header, Spinner } from '../components'
import Text from '../i18n/Text.tsx'
import { t } from '../i18n/messages.ts'
import TermsModal from './TermsModal.tsx'
import './TermsPage.css'

// 다음 화면(회원가입, 닉네임 입력)이 router state로 받는 값
export type TermsAgreedState = {
  agreements: Agreement[] // 목록의 모든 약관과 동의 여부
}

// 목록 불러오기 상태: 불러오는 중 / 성공 / 실패(화면 문구)
type LoadState = { status: 'loading' } | { status: 'done'; terms: TermSummary[] } | { status: 'error'; message: string }

export default function TermsPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  // Google 신규 가입이면 서버가 주소에 붙여 보내는 1회용 값 (없으면 이메일 가입)
  const signupToken = searchParams.get('signupToken')

  const [state, setState] = useState<LoadState>({ status: 'loading' })
  const [checked, setChecked] = useState<Set<TermCode>>(new Set()) // 체크한 약관 코드
  const [openTerm, setOpenTerm] = useState<TermSummary | null>(null) // 자세히보기를 연 약관 (없으면 null)

  // 약관 목록 불러오기 (화면을 떠난 뒤 도착한 응답은 버림)
  useEffect(() => {
    let active = true
    getTerms()
      .then((terms) => {
        if (!active) return
        // 빈 목록이면 동의할 항목이 없어 진행할 수 없으므로 오류로 처리 (예: 새 약관 시행일을 미래로 잘못 넣은 경우)
        if (terms.length === 0) {
          console.error('시행 중인 약관이 없어 기본 오류 문구를 보여 줍니다')
          setState({ status: 'error', message: t('error.fallback') })
          return
        }
        setState({ status: 'done', terms })
      })
      .catch((error: unknown) => {
        if (active) setState({ status: 'error', message: getUserMessage(error, t('error.fallback')) })
      })
    return () => {
      active = false
    }
  }, [])

  const terms = state.status === 'done' ? state.terms : []
  const allChecked = terms.length > 0 && terms.every((term) => checked.has(term.termCode))
  const requiredChecked = terms.length > 0 && terms.filter((term) => term.required).every((term) => checked.has(term.termCode))

  // 항목 하나 체크/해제
  function setTermChecked(code: TermCode, value: boolean) {
    setChecked((prev) => {
      const next = new Set(prev)
      if (value) next.add(code)
      else next.delete(code)
      return next
    })
  }

  // 전체 약관 동의: 모든 항목 일괄 체크/해제
  function setAllChecked(value: boolean) {
    setChecked(value ? new Set(terms.map((term) => term.termCode)) : new Set())
  }

  // [다음으로]: 동의 결과를 들고 다음 화면으로 이동
  function handleNext() {
    if (!requiredChecked) return
    const agreed: TermsAgreedState = {
      agreements: terms.map((term) => ({ termCode: term.termCode, agreed: checked.has(term.termCode) })),
    }
    if (signupToken) {
      navigate(`/join/nickname?${new URLSearchParams({ signupToken }).toString()}`, { state: agreed })
    } else {
      navigate('/join', { state: agreed })
    }
  }

  return (
    <div className="terms-page">
      <Header />
      <main className="terms-main">
        <div className="terms-form">
          <div className="terms-top">
            <div className="terms-heading">
              <h1 className="terms-title">
                <Text id="terms.title" />
              </h1>
              <p className="terms-subtitle">
                <Text id="terms.subtitle" />
              </p>
            </div>

            {state.status === 'loading' && (
              <div className="terms-status">
                <Spinner tone="on-light" />
              </div>
            )}
            {state.status === 'error' && (
              <p className="terms-status terms-error" role="alert">
                {state.message}
              </p>
            )}
            {state.status === 'done' && (
              <div className="terms-group">
                <label className="terms-all">
                  <span className="terms-check">
                    <Checkbox checked={allChecked} onChange={(e) => setAllChecked(e.target.checked)} />
                  </span>
                  <span className="terms-all-label">
                    <Text id="terms.agreeAll" />
                  </span>
                </label>
                <ul className="terms-list">
                  {terms.map((term) => (
                    <li key={term.termCode} className="terms-item">
                      <label className="terms-item-label">
                        <span className="terms-check">
                          <Checkbox
                            checked={checked.has(term.termCode)}
                            onChange={(e) => setTermChecked(term.termCode, e.target.checked)}
                          />
                        </span>
                        <span className="terms-item-text">
                          <Text id={term.required ? 'terms.required' : 'terms.optional'} /> {term.title}
                        </span>
                      </label>
                      <button
                        type="button"
                        className="terms-detail"
                        aria-label={`${term.title} ${t('terms.detail')}`}
                        onClick={() => setOpenTerm(term)}
                      >
                        {/* alt="": 버튼 이름은 aria-label로 전달 */}
                        <img src="/icons/arrow-forward.svg" alt="" width="11.775" height="20" />
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </div>
          <Button className="terms-next" disabled={!requiredChecked} onClick={handleNext}>
            <Text id="terms.next" />
          </Button>
        </div>
      </main>

      {/* key: 다른 약관을 열면 모달을 새로 만들어 이전 약관 전문이 남지 않게 함 */}
      {openTerm && (
        <TermsModal
          key={openTerm.termCode}
          term={openTerm}
          onCancel={() => setOpenTerm(null)}
          onAgree={() => {
            setTermChecked(openTerm.termCode, true)
            setOpenTerm(null)
          }}
        />
      )}
    </div>
  )
}
