// 약관 자세히보기 모달 (WEB-JOIN-01-E): 약관 전문 표시, [취소]는 체크 변경 없이 닫기, [동의]는 해당 항목 체크 후 닫기
import { useEffect, useRef, useState } from 'react'
import Markdown from 'react-markdown' // 마크다운 렌더링 (HTML 태그는 실행하지 않고 글자로 처리)
import { getUserMessage } from '../api'
import { getTerm } from '../api/terms.ts'
import type { TermDetail, TermSummary } from '../api/terms.ts'
import { Button, Spinner } from '../components'
import Text from '../i18n/Text.tsx'
import { t } from '../i18n/messages.ts'

type TermsModalProps = {
  term: TermSummary // 열어 볼 약관 (목록의 항목)
  onCancel: () => void
  onAgree: () => void
}

// 불러오기 상태: 불러오는 중 / 성공(전문) / 실패(화면 문구)
type LoadState = { status: 'loading' } | { status: 'done'; detail: TermDetail } | { status: 'error'; message: string }

export default function TermsModal({ term, onCancel, onAgree }: TermsModalProps) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [state, setState] = useState<LoadState>({ status: 'loading' })

  // 화면에 붙으면 모달로 열기 (showModal: 뒤쪽 화면 조작 막기, Esc로 닫기, 포커스를 모달 안에 가둠)
  // 이미 열려 있으면 다시 열지 않음 (개발 모드 StrictMode는 이 코드를 두 번 실행)
  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  // 약관 전문 불러오기 (다른 약관으로 바뀌거나 닫힌 뒤 도착한 응답은 버림)
  useEffect(() => {
    let active = true
    getTerm(term.termCode)
      .then((detail) => {
        if (active) setState({ status: 'done', detail })
      })
      .catch((error: unknown) => {
        if (active) setState({ status: 'error', message: getUserMessage(error, t('error.fallback')) })
      })
    return () => {
      active = false
    }
  }, [term.termCode])

  return (
    <dialog
      ref={dialogRef}
      className="terms-modal"
      aria-labelledby="terms-modal-title"
      // Esc 키: 브라우저가 닫기 전에 [취소]와 같게 처리 (닫는 것은 부모가 모달을 화면에서 빼서 처리)
      onCancel={(e) => {
        e.preventDefault()
        onCancel()
      }}
      // 브라우저가 cancel 없이 직접 닫은 경우에도 부모의 열린 약관 값을 비움 (남아 있으면 같은 약관을 다시 열 수 없음)
      onClose={onCancel}
    >
      <div className="terms-modal-header">
        <h2 id="terms-modal-title" className="terms-modal-title">
          <Text id="terms.modalTitle" />
        </h2>
      </div>
      <div className="terms-modal-body">
        <h3 className="terms-modal-term">
          {term.title} <Text id={term.required ? 'terms.required' : 'terms.optional'} />
        </h3>
        {state.status === 'loading' && (
          <div className="terms-modal-status">
            <Spinner tone="on-light" />
          </div>
        )}
        {state.status === 'error' && (
          <p className="terms-modal-status terms-modal-error" role="alert">
            {state.message}
          </p>
        )}
        {state.status === 'done' && (
          <div className="terms-content">
            <Markdown>{state.detail.content}</Markdown>
          </div>
        )}
      </div>
      <div className="terms-modal-footer">
        <Button size="m" className="terms-modal-cancel" onClick={onCancel}>
          <Text id="terms.cancel" />
        </Button>
        {/* 전문을 불러와 보여 준 뒤에만 동의 가능 (불러오는 중·실패면 내용을 본 적이 없으므로 비활성) */}
        <Button size="m" disabled={state.status !== 'done'} onClick={onAgree}>
          <Text id="terms.agree" />
        </Button>
      </div>
    </dialog>
  )
}
