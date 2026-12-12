"""환경변수 설정 (docs/ops/env.md > 2. AI 서버).

- 앱을 만들 때 한 번 읽는다. 필수 키가 없거나 값이 잘못되면 시작에 실패한다.
- 에러 문장에는 키 이름과 오류 종류만 남긴다. 받은 값(토큰 등)은 남기지 않는다.
- `API_DOCS_ENABLED`(선택, 기본 꺼짐)는 API 문서 경로 스위치다.
- LLM 관련 키(`LLM_*`)는 LLM 호출을 구현할 때 추가한다.
"""

from functools import lru_cache
from typing import Any, Literal

from pydantic import SecretStr, ValidationError, field_validator
from pydantic_core import PydanticCustomError
from pydantic_settings import BaseSettings, SettingsConfigDict

LogLevel = Literal["DEBUG", "INFO", "WARNING", "ERROR", "CRITICAL"]


class SettingsError(Exception):
    """설정 검증 실패. 메시지에는 키 이름과 오류 종류만 담는다."""


class Settings(BaseSettings):
    # 로컬 실행은 ai-server/.env를 읽는다. 같은 키의 환경변수가 있으면 환경변수가 먼저다
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    ai_internal_token: SecretStr
    rubric_version: str
    log_level: LogLevel = "INFO"
    # 로컬에서만 켠다. 켜면 /docs·/redoc·/openapi.json을 토큰 없이 연다
    # (백엔드가 Swagger를 local 프로필에서만 여는 것과 같은 동작)
    api_docs_enabled: bool = False

    @field_validator("ai_internal_token", "rubric_version", mode="before")
    @classmethod
    def _reject_blank(cls, value: Any) -> Any:
        # `.env.example`을 그대로 복사한 `KEY=`도 누락으로 본다 (빈 토큰끼리 인증이 통과하지 않게)
        if isinstance(value, str) and not value.strip():
            raise PydanticCustomError("empty", "값이 비어 있다")
        return value

    @field_validator("log_level", mode="before")
    @classmethod
    def _upper_log_level(cls, value: Any) -> Any:
        return value.upper() if isinstance(value, str) else value


def load_settings(**overrides: Any) -> Settings:
    """설정을 읽어 검증한다. 실패하면 `SettingsError`."""
    try:
        return Settings(**overrides)
    except ValidationError as error:
        problems = ", ".join(
            f"{'.'.join(str(part) for part in item['loc']).upper()}({item['type']})"
            for item in error.errors()
        )
        # 원래 에러 문장에는 받은 값이 들어가므로 연결을 끊는다
        raise SettingsError(f"환경변수 설정 오류: {problems}") from None


@lru_cache
def get_settings() -> Settings:
    """실행 환경의 설정. `create_app`에 설정을 넘기지 않았을 때만 쓴다."""
    return load_settings()
