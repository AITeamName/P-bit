// 주소(URL)별 화면 표
import { Navigate, Route, Routes } from 'react-router' // Navigate: 다른 주소로 보내기, Routes: 표 전체, Route: 표의 한 줄
import ProtectedRoute from './ProtectedRoute.tsx' // 로그인해야 볼 수 있게 지키는 문지기
import AuthCallbackPage from '../pages/AuthCallbackPage.tsx'
import LoginPage from '../pages/LoginPage.tsx'
import NicknamePage from '../pages/NicknamePage.tsx'
import OnboardingPage from '../pages/OnboardingPage.tsx'
import SignupPage from '../pages/SignupPage.tsx'
import TermsPage from '../pages/TermsPage.tsx'

export default function AppRoutes() {
  return (
    // 현재 주소와 맞는 한 줄만 표시, 표에 없는 주소는 빈 화면
    <Routes>
      {/* 첫 주소: 전용 화면이 없어 로그인 화면으로 이동 (replace: 뒤로 가기에 / 를 남기지 않음) */}
      <Route path="/" element={<Navigate to="/login" replace />} />
      <Route path="/login" element={<LoginPage />} />
      {/* 약관 동의 화면 (Google 가입이면 주소에 signupToken) */}
      <Route path="/join/terms" element={<TermsPage />} />
      {/* 회원가입 화면 (약관 화면이 넘긴 동의 결과가 없으면 약관 화면으로) */}
      <Route path="/join" element={<SignupPage />} />
      {/* Google 신규 가입 화면 (약관 동의 결과가 없으면 약관 화면으로) */}
      <Route path="/join/nickname" element={<NicknamePage />} />
      {/* Google 로그인 후 돌아오는 주소 (주소의 code로 로그인 처리) */}
      <Route path="/auth/callback" element={<AuthCallbackPage />} />
      {/* 주소 없는 Route: 안쪽 경로 전체를 문지기 부품으로 감쌈 (안쪽은 로그인해야 접근) */}
      <Route element={<ProtectedRoute />}>
        {/* 온보딩 화면 (단계는 화면 안에서 바뀌고 주소는 하나) */}
        <Route path="/onboarding" element={<OnboardingPage />} />
      </Route>
    </Routes>
  )
}
