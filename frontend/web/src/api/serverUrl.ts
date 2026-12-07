// 서버 주소 해석: .env 값으로 API 주소와 Google 로그인 시작 주소 계산

// raw: .env의 서버 주소, pageOrigin: 지금 화면을 연 서버 (예: https://app.example.com)
export function resolveServerUrls(raw: string | undefined, pageOrigin: string) {
  // 기본값 없음: 주소가 없으면 엉뚱한 서버로 요청되지 않게 즉시 중단
  if (!raw) throw new Error('VITE_API_BASE_URL이 설정되지 않았습니다. .env.example을 .env로 복사하세요.')
  // 전체 주소(http, https)나 /로 시작하는 경로만 허용
  // ?, #, 역슬래시, 공백 문자(탭, 줄바꿈 포함)는 제외: 뒤에 /auth/login 같은 경로를 이어 붙여서 요청 주소가 깨짐
  // 경로는 //로 시작하는 값도 제외: 브라우저가 역슬래시를 /로 읽고 탭과 줄바꿈을 지워서 다른 서버 주소가 될 수 있음
  if (!/^(https?:\/\/[^\\\s?#]+|\/(?!\/)[^\\\s?#]*)$/.test(raw)) {
    throw new Error('VITE_API_BASE_URL은 http://, https://로 시작하는 주소이거나 /로 시작하는 경로여야 합니다 (?, #, 역슬래시, 공백은 쓸 수 없습니다)')
  }
  // Google 로그인 시작 주소는 Base URL(/api/v1) 밖에 있어서 서버 부분만 따로 사용
  // origin: 주소의 서버 부분 (경로만 적은 값이면 pageOrigin)
  const { origin } = new URL(raw, pageOrigin)
  return {
    apiBaseUrl: raw.replace(/\/+$/, ''), // 끝의 / 제거 (경로를 이어 붙일 때 // 방지)
    googleLoginUrl: `${origin}/oauth2/authorization/google?client=web`,
  }
}
