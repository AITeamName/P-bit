// 끝나지 않은 서버 로그아웃 표시 (서버 로그아웃이 실패해 refresh 쿠키가 남아 있을 수 있다는 뜻)
// 새로고침하거나 브라우저를 껐다 켜도 남아야 해서 localStorage에 저장 (토큰이 아니라 표시만 저장)
const KEY = 'pbit.logoutPending'

// 저장소를 쓸 수 없는 환경(브라우저 설정으로 차단 등)에서도 로그아웃과 로그인은 되어야 해서 오류를 던지지 않음
function withStorage<T>(action: (storage: Storage) => T, unavailable: T): T {
  try {
    return action(localStorage)
  } catch (error) {
    console.error('브라우저 저장소를 쓸 수 없어 로그아웃 표시를 처리하지 못했습니다', error)
    return unavailable
  }
}

export function isLogoutPending(): boolean {
  return withStorage((storage) => storage.getItem(KEY) !== null, false)
}

export function markLogoutPending() {
  withStorage((storage) => storage.setItem(KEY, '1'), undefined)
}

export function clearLogoutPending() {
  withStorage((storage) => storage.removeItem(KEY), undefined)
}
