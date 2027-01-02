// 온보딩 화면 (WEB-ONB-00 ~ 05, /onboarding)
// 지금은 단계별 제목과 이동만 있음 (내용: KAN-74 ~ 76, 결과 화면: KAN-77)
import { useState } from 'react'
import type { MessageKey } from '../i18n/messages.ts'
import OnboardingLayout from './OnboardingLayout.tsx'

// 단계 순서대로의 제목
const STEP_TITLES: MessageKey[] = [
  'onboarding.purposeTitle', // WEB-ONB-00 AI 사용 목적
  'onboarding.levelTitle', // WEB-ONB-001 자가 레벨
  'onboarding.promptTitle', // WEB-ONB-02 프롬프트 작성
  'onboarding.elementsTitle', // WEB-ONB-03 중요 요소 선택
  'onboarding.compareTitle', // WEB-ONB-04 Before/After 비교
  'onboarding.reasonTitle', // WEB-ONB-05 선택 이유
]

export default function OnboardingPage() {
  const [step, setStep] = useState(1) // 현재 단계 (새로고침하면 첫 단계부터 다시 시작)
  const isLast = step === STEP_TITLES.length

  return (
    <OnboardingLayout
      step={step}
      title={STEP_TITLES[step - 1]}
      onPrev={step > 1 ? () => setStep(step - 1) : undefined}
      onNext={() => setStep(step + 1)}
      nextDisabled={isLast} // 다음에 갈 결과 화면이 아직 없음 (KAN-77)
    />
  )
}
