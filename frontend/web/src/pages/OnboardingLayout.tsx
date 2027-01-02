// 온보딩 화면 공통 틀 (WEB-ONB-00 ~ 05: 머리말, 단계 막대, 제목, 내용, [이전]·[다음])
// 결과 화면(WEB-ONB-06)은 막대와 버튼이 없어 이 틀을 쓰지 않음
import type { ReactNode } from 'react'
import { Button, Header } from '../components' // 공통 화면 부품
import Text from '../i18n/Text.tsx' // 화면 문구 표시
import { t } from '../i18n/messages.ts' // 글자만 필요한 곳의 문구
import type { MessageKey } from '../i18n/messages.ts'
import './OnboardingLayout.css'

export const ONBOARDING_STEP_COUNT = 6

// 단계 막대: 현재 단계까지 보라색으로 채움 (step: 1부터 시작)
function StepProgress({ step }: { step: number }) {
  return (
    // 스크린 리더는 칸 대신 "6단계 중 2단계"로 읽음
    <div
      className="onboarding-progress"
      role="progressbar"
      aria-label={t('onboarding.progressLabel')}
      aria-valuemin={1}
      aria-valuemax={ONBOARDING_STEP_COUNT}
      aria-valuenow={step}
      aria-valuetext={t('onboarding.progressValue').replace('{total}', String(ONBOARDING_STEP_COUNT)).replace('{step}', String(step))}
    >
      {Array.from({ length: ONBOARDING_STEP_COUNT }, (_, index) => (
        <span key={index} className={index < step ? 'onboarding-progress-bar onboarding-progress-done' : 'onboarding-progress-bar'} />
      ))}
    </div>
  )
}

type OnboardingLayoutProps = {
  step: number // 현재 단계 (1 ~ ONBOARDING_STEP_COUNT)
  title: MessageKey
  onPrev?: () => void // 없으면 [이전] 버튼을 그리지 않음 (첫 단계)
  onNext: () => void
  nextDisabled?: boolean // 아직 고르거나 입력하지 않아 넘어갈 수 없음
  nextLoading?: boolean // 서버 응답을 기다리는 중 (그동안 [이전]도 누를 수 없음)
  children?: ReactNode // 단계별 내용
}

export default function OnboardingLayout({ step, title, onPrev, onNext, nextDisabled, nextLoading, children }: OnboardingLayoutProps) {
  return (
    <div className="onboarding-page">
      <Header />
      <main className="onboarding-main">
        <div className="onboarding-form">
          <StepProgress step={step} />
          <div className="onboarding-content">
            <h1 className="onboarding-title">
              <Text id={title} />
            </h1>
            {children}
          </div>
          <div className="onboarding-actions">
            {onPrev && (
              <Button variant="lined" onClick={onPrev} disabled={nextLoading}>
                <Text id="onboarding.prev" />
              </Button>
            )}
            <Button onClick={onNext} disabled={nextDisabled} loading={nextLoading}>
              <Text id="onboarding.next" />
            </Button>
          </div>
        </div>
      </main>
    </div>
  )
}
