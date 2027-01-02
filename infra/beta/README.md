# 베타 서버 컨테이너 구성 (`infra/beta`)

> 담당: 클라우드(INFRA) · KAN-130
> 서버 구성의 기준은 `docs/dev/specs/architecture.md` > `베타 구성`, 대기 시간의 기준은 `docs/dev/specs/interfaces.md` > `4.1 타임아웃`이다.

| 파일 | 역할 |
| --- | --- |
| `docker-compose.yml` | 서버와 로컬이 함께 쓰는 구성. Nginx · 백엔드 · AI 서버 |
| `docker-compose.local.yml` | 로컬에서만 겹쳐 쓰는 설정. 이미지 빌드, 확인용 DB, 8090 포트 |
| `nginx/default.conf` | 사용자 쪽(80)과 AI 앞(8081, 내부 전용) 설정 |
| `.env.example` | 로컬 확인용 가짜 값 |

## 내부 주소

| 컨테이너 | 내부 주소 | 서버 밖에서 접속 |
| --- | --- | --- |
| `nginx` | `nginx:80` (사용자 쪽) · `nginx:8081` (AI 앞) | 80 · 443만 가능 |
| `backend` | `backend:8080` | 불가 |
| `ai-server` | `ai-server:8001` | 불가 |

백엔드의 `AI_BASE_URL`은 `http://nginx:8081`이다. AI 서버를 직접 부르면 30초·1MB 제한을 거치지 않는다.

## 로컬에서 확인하기

Docker Desktop을 켠 뒤 실행한다. 첫 실행은 이미지를 빌드하느라 오래 걸린다.

```bash
cd infra/beta
cp .env.example .env
docker compose up -d --build --wait
curl http://localhost:8090/actuator/health   # "status":"UP"이 나오면 정상
```

| 하고 싶은 것 | 명령 |
| --- | --- |
| 상태 보기 | `docker compose ps` |
| 로그 보기 | `docker compose logs -f nginx` |
| 메모리 보기 | `docker stats --no-stream` |
| 끄기 (확인용 DB도 지워짐) | `docker compose down` |

- `docker compose config`는 비밀값까지 화면에 보여 준다. 서버에서는 실행 결과를 공유하지 않는다.
