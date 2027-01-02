# API 명세

프론트(웹·익스텐션) ↔ 백엔드 API의 **공통 규칙**만 적는다. 엔드포인트별 요청·응답은 코드에서 자동 생성되는 Swagger가 기준이다.

## 1. 기본

| 항목 | 규칙 |
| --- | --- |
| Base URL | `/api/v1` |
| 엔드포인트 명세 | Swagger UI — 로컬 `http://localhost:8080/swagger-ui.html` (`local` 프로필에서만 열린다) |
| 형식 | JSON, 필드 이름 camelCase |
| 시간 | ISO 8601 UTC, 끝에 `Z` (예: `2026-11-23T03:00:00Z`). 한국 시간 변환은 화면에서 한다 |
| ID | UUID 문자열 |
| 요청 추적 | 모든 응답에 `X-Request-Id` 헤더. 에러 응답 `error.requestId`와 같은 값이다. 문의·버그 제보 때 이 값을 같이 준다 |
| CORS | 허용 출처만 호출 가능, `credentials` 허용. 응답 헤더 중 `X-Request-Id`, `Retry-After`를 읽을 수 있다 |

## 2. 인증

### 2.1 토큰

| 토큰 | 형식 | 유효 시간 | 전달 |
| --- | --- | --- | --- |
| Access Token | JWT | 30분 | 응답 본문 `accessToken` → 요청 헤더 `Authorization: Bearer {accessToken}` |
| Refresh Token | 불투명 문자열 | 14일 | 웹: 쿠키 `refresh_token` (본문에 없음). 익스텐션: 본문 (익스텐션 로그인 구현 시 확정) |

- 응답 본문 `expiresIn`은 Access 유효 시간(초)이다.
- Access는 메모리에만 둔다. Refresh 쿠키는 `HttpOnly`라 스크립트로 읽을 수 없고, 읽을 필요도 없다.

### 2.2 Refresh 쿠키 (웹)

| 속성 | 값 | 이유 |
| --- | --- | --- |
| `HttpOnly` | 켬 | 스크립트가 토큰을 읽지 못하게 한다 |
| `SameSite` | `Lax` | 다른 사이트에서 보낸 요청에는 실리지 않는다 |
| `Path` | `/api/v1/auth` | 재발급·로그아웃 요청에만 실린다 |
| `Max-Age` | 1209600 (14일) | Refresh 유효 시간과 같다 |
| `Secure` | 운영 켬 · 로컬 끔 | 로컬은 http라 켜면 저장되지 않는다 |

- 쿠키를 주고받으려면 웹은 `/auth/*` 요청에 `credentials: 'include'`(axios는 `withCredentials: true`)를 붙인다.
- 운영은 웹과 API를 같은 도메인 하위(예: `pbit.com` / `api.pbit.com`)에 둔다. 다른 도메인이면 쿠키가 실리지 않는다.

### 2.3 웹 흐름

| 상황 | 호출 | 결과 |
| --- | --- | --- |
| 가입·로그인 | `POST /auth/signup` · `POST /auth/login` | 본문에 Access, `Set-Cookie`로 Refresh |
| 일반 API | `Authorization: Bearer {Access}` | |
| 새로고침·Access 만료 | `POST /auth/refresh` (쿠키 자동 전송) | 새 Access + 새 Refresh 쿠키. 이전 Refresh는 폐기된다 |
| 로그아웃 | `POST /auth/logout` (쿠키 자동 전송) | 항상 204 + 쿠키 삭제. Access 불필요 |

재발급·로그아웃은 Access가 만료된 상태에서도 부를 수 있도록 인증 없이 열려 있다.

### 2.4 401 처리

| `error.code` | 뜻 | 프론트 동작 |
| --- | --- | --- |
| `TOKEN_EXPIRED` | Access 만료 | `POST /auth/refresh` 후 원래 요청을 한 번 다시 보낸다 |
| `TOKEN_INVALID` | Access 없음·위조·회원 없음 | 로그인 화면으로 |
| `REFRESH_TOKEN_INVALID` | Refresh 없음·만료·폐기·이미 사용 | 로그인 화면으로 |
| `INVALID_CREDENTIALS` | 로그인 이메일·비밀번호 불일치 | 로그인 폼에 `userMessage` 표시 |
| `OAUTH_CODE_INVALID` | Google 로그인 code를 서버가 모름·만료·이미 사용·다른 브라우저 | 로그인 화면으로 |
| `SIGNUP_TOKEN_INVALID` | signupToken 위조·만료·이미 사용·다른 브라우저 | Google 로그인부터 다시 |

- 여러 요청이 동시에 `TOKEN_EXPIRED`를 받으면 재발급은 한 번만 하고 나머지는 그 결과를 기다린다. Refresh는 한 번 쓰면 폐기되므로 동시에 두 번 부르면 하나는 `REFRESH_TOKEN_INVALID`가 된다.

### 2.5 Google 로그인 (웹)

시작은 브라우저를 `GET /oauth2/authorization/google?client=web`으로 이동시킨다. `/api/v1`이 붙지 않고 `fetch`로 부르지 않는다. 화면 이동(302)이라 Swagger에 나오지 않으므로 여기에 적는다.

- `client=web`은 지금 서버가 읽지 않는다. 익스텐션 로그인이 생기면 웹과 구분하려고 남겨 둔 값이라 웹은 그대로 붙인다.

| Google 인증 결과 | 302 이동 |
| --- | --- |
| 기존 Google 회원 | `{WEB}/auth/callback?code=...` |
| 신규 | `{WEB}/join/terms?signupToken=...` (약관 동의 → 닉네임 입력 순서. 웹이 `signupToken`을 닉네임 화면으로 넘긴다) |
| 같은 이메일의 이메일 가입(LOCAL) 회원이 있음 | `{WEB}/login?error=email_exists` |
| 실패·취소·이메일 미인증·탈퇴 회원 | `{WEB}/login?error=oauth_failed` |

| 다음 호출 | 보내는 값 | 결과 |
| --- | --- | --- |
| `POST /auth/oauth/exchange` | `code` (60초, 1회용) | 로그인과 같다. 본문에 Access, `Set-Cookie`로 Refresh |
| `POST /auth/oauth/signup` | `signupToken` (10분, 1회용. 약관 동의·닉네임 입력 시간 포함), `nickname`, `agreements` | 가입과 같다. 201, 본문에 Access, `Set-Cookie`로 Refresh |

- 기존 회원은 이메일이 아니라 Google 고유 ID로 찾는다.
- `code`와 `signupToken`은 의미 없는 랜덤 문자열이다. 주소에 실리므로 개인정보를 넣지 않는다.
- 두 값은 Google 로그인을 한 브라우저에서만 쓸 수 있다. 서버가 심은 `HttpOnly` 쿠키 `oauth_browser`로 확인하므로 웹은 `credentials: 'include'`로 보낸다.
- 두 값은 서버 메모리에 둔다. 서버가 재시작되면 사라지므로 Google 로그인부터 다시 한다.

## 3. 에러 응답

### 3.1 형식

모든 에러는 같은 모양이다. `message` 필드는 없다.

```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "userMessage": "입력한 내용을 다시 확인해주세요.",
    "retryable": false,
    "requestId": "8f1c2a4e-5b6d-4e7f-9a0b-1c2d3e4f5a6b",
    "fieldErrors": [
      { "field": "email", "reason": "올바른 이메일 형식이 아니에요" }
    ]
  },
  "fallback": null
}
```

| 필드 | 설명 |
| --- | --- |
| `code` | 에러 코드. 프론트 분기는 이 값으로 한다 |
| `userMessage` | 화면에 그대로 보여줄 문구 |
| `retryable` | 같은 요청을 다시 보내면 성공할 수 있는지 |
| `requestId` | `X-Request-Id`와 같은 값 |
| `fieldErrors` | 입력 검증 실패 시 필드별 이유. 없으면 빈 배열 |
| `fallback` | AI 기능 실패 시 대체 결과. `AI_INVALID_RESPONSE`일 때만 담기고, 그 밖에는 `null` (3.3) |

### 3.2 에러 코드

코드 기준: `backend/src/main/java/com/pbit/api/global/error/ErrorCode.java`

| 코드 | HTTP | userMessage | 상황 |
| --- | --- | --- | --- |
| `VALIDATION_ERROR` | 400 | 입력한 내용을 다시 확인해주세요. | 입력 형식 오류. `fieldErrors` 참고 |
| `REQUIRED_TERMS_NOT_AGREED` | 400 | 필수 약관에 동의해주세요. | 가입 시 필수 약관 미동의 |
| `PASSWORD_MISMATCH` | 400 | 비밀번호가 일치하지 않아요. | 가입 시 비밀번호 확인 불일치 |
| `INVALID_CREDENTIALS` | 401 | 이메일 또는 비밀번호를 확인해주세요. | 로그인 실패 (원인을 구분하지 않는다) |
| `TOKEN_EXPIRED` | 401 | 로그인이 만료되었어요. | Access 만료 |
| `TOKEN_INVALID` | 401 | 다시 로그인해주세요. | Access 없음·위조 |
| `REFRESH_TOKEN_INVALID` | 401 | 다시 로그인해주세요. | Refresh 문제 |
| `OAUTH_CODE_INVALID` | 401 | 다시 로그인해주세요. | 모르는 exchange code·만료(60초)·이미 사용·다른 브라우저 |
| `SIGNUP_TOKEN_INVALID` | 401 | 가입 시간이 지났어요. 다시 시도해주세요. | signupToken 위조·만료(10분)·이미 사용·다른 브라우저 |
| `FORBIDDEN` | 403 | 접근 권한이 없어요. | 다른 사용자의 데이터 |
| `NOT_FOUND` | 404 | 요청한 주소를 찾을 수 없어요. | 없는 경로 |
| `TERM_NOT_FOUND` | 404 | 약관을 찾을 수 없어요. | 없는 약관 코드 |
| `METHOD_NOT_ALLOWED` | 405 | 지원하지 않는 요청이에요. | 잘못된 HTTP 메서드 |
| `EMAIL_DUPLICATED` | 409 | 이미 사용 중인 이메일이에요. | 가입 시 이메일 중복 |
| `NICKNAME_DUPLICATED` | 409 | 이미 사용 중인 닉네임이에요. | 가입 시 닉네임 중복 |
| `SESSION_STATE_INVALID` | 409 | 진행 순서가 맞지 않아요. 처음부터 다시 시도해주세요. | 코칭 세션의 단계 순서 위반, 이미 끝난 세션 |
| `ONBOARDING_ALREADY_COMPLETED` | 409 | 이미 온보딩을 마쳤어요. | 온보딩을 마친 회원이 온보딩 시작을 다시 호출 |
| `PROMPT_TOO_SHORT` | 422 | 프롬프트를 조금만 더 적어주세요. | 프롬프트가 너무 짧음. 기준은 `interfaces.md` 3.10 |
| `AI_RATE_LIMITED` | 429 | 잠시 후 다시 시도해주세요. | AI 서버 사용량 한도 초과. `Retry-After` 헤더(초)를 같이 보낸다 |
| `INTERNAL_ERROR` | 500 | 잠시 후 다시 시도해주세요. | 예상하지 못한 서버 오류 |
| `AI_INVALID_RESPONSE` | 502 | 잠시 후 다시 시도해주세요. | AI 서버가 판정 결과를 만들지 못함. `fallback`을 같이 보낸다 (3.3) |
| `AI_UNAVAILABLE` | 503 | 잠시 후 다시 시도해주세요. | AI 서버 연결 실패·응답 지연·점검 중 |

- `PROMPT_TOO_SHORT`·`AI_*` 코드는 AI 서버가 화면용 문구를 보내면 그 문구를 `userMessage`로 쓴다. 위 표의 문구는 AI 서버가 문구를 보내지 않을 때(연결 실패 등) 쓴다.
- `AI_*` 코드의 `retryable`은 `true`다. 자동 재시도하지 않고, 사용자가 재시도 버튼으로 다시 보낸다.
- AI 서버 에러를 이 코드로 바꾸는 기준은 `interfaces.md` 6.2.

### 3.3 fallback

`AI_INVALID_RESPONSE`일 때 AI 서버가 코드로 계산한 값(모호표현·글자 수)을 담는다. 요소 판정이 없으므로 레벨·충족률은 담지 않는다. 구조와 규칙은 `interfaces.md` 3.10·3.12를 따르고, 필드 이름만 camelCase로 바꾼다.

```json
"fallback": {
  "ambiguity": {
    "hits": [{ "text": "간단하게", "start": 18, "end": 22, "rule": "vague_quantity" }],
    "matchedRules": ["vague_quantity"]
  },
  "metrics": { "promptCharLen": 27, "revisionCount": 0 }
}
```

## 4. 변경 규칙

- API를 추가·변경하면 컨트롤러의 Swagger 어노테이션(`@Operation`, `@ApiResponse`)을 같이 고친다.
- 이 문서의 공통 규칙(인증·쿠키·에러 형식·에러 코드)을 바꾸면 이 문서를 먼저 고치고 프론트에 공유한다.
- 웹 연동 중 명세와 다르게 구현한 내용은 노션 연동 기록 변경 로그에 남긴다.

## 변경 이력

| 날짜 | 내용 | 작성 |
| --- | --- | --- |
| 2026-11-23 | 공통 규칙 작성. 엔드포인트별 명세는 Swagger로 대체 (KAN-81) | 백엔드(BE) |
| 2026-11-29 | Google 로그인 흐름과 에러 코드 2개 추가 (KAN-68) | 백엔드(BE) |
| 2026-12-01 | 에러 코드 `SESSION_STATE_INVALID` 추가 (KAN-89) | 백엔드(BE) |
| 2026-12-02 | 2.5 `client=web` 설명 추가 (KAN-68 리뷰) | 백엔드(BE) |
| 2026-12-10 | AI 연동 에러 코드 4개(`PROMPT_TOO_SHORT`, `AI_RATE_LIMITED`, `AI_INVALID_RESPONSE`, `AI_UNAVAILABLE`)와 3.3 `fallback` 추가 (KAN-90) | 백엔드(BE) |
| 2026-12-13 | 에러 코드 `ONBOARDING_ALREADY_COMPLETED` 추가 (KAN-91) | 백엔드(BE) |
| 2026-12-26 | 2.5 Google 신규 회원 이동 주소를 `/join/terms`로 변경 (KAN-110) | 백엔드(BE) |
