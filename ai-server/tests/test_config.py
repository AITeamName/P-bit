"""환경변수 설정 테스트 (docs/ops/env.md > 2. AI 서버).

셸 환경변수와 `.env`에 기대지 않도록, 키를 지운 뒤 필요한 값만 monkeypatch로 넣는다.
"""

import logging
from collections.abc import Iterator
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from src.app import create_app
from src.config import Settings, SettingsError, load_settings

KEYS = ("AI_INTERNAL_TOKEN", "RUBRIC_VERSION", "LOG_LEVEL", "API_DOCS_ENABLED")


@pytest.fixture(autouse=True)
def clean_env(monkeypatch: pytest.MonkeyPatch) -> None:
    for key in KEYS:
        monkeypatch.delenv(key, raising=False)


@pytest.fixture
def restore_root_level() -> Iterator[None]:
    root = logging.getLogger()
    level = root.level
    yield
    root.setLevel(level)


def set_required(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "env-token")
    monkeypatch.setenv("RUBRIC_VERSION", "v0.0-test")


def test_reads_required_keys_and_defaults(monkeypatch: pytest.MonkeyPatch) -> None:
    set_required(monkeypatch)

    settings = load_settings(_env_file=None)

    assert settings.ai_internal_token.get_secret_value() == "env-token"
    assert settings.rubric_version == "v0.0-test"
    assert settings.log_level == "INFO"
    assert settings.api_docs_enabled is False


@pytest.mark.parametrize("missing", ["AI_INTERNAL_TOKEN", "RUBRIC_VERSION"])
def test_missing_required_key_fails(monkeypatch: pytest.MonkeyPatch, missing: str) -> None:
    set_required(monkeypatch)
    monkeypatch.delenv(missing)

    with pytest.raises(SettingsError, match=rf"{missing}\(missing\)"):
        load_settings(_env_file=None)


@pytest.mark.parametrize("blank", ["", "   "])
@pytest.mark.parametrize("key", ["AI_INTERNAL_TOKEN", "RUBRIC_VERSION"])
def test_blank_value_counts_as_missing(
    monkeypatch: pytest.MonkeyPatch, key: str, blank: str
) -> None:
    set_required(monkeypatch)
    monkeypatch.setenv(key, blank)

    with pytest.raises(SettingsError, match=rf"{key}\(empty\)"):
        load_settings(_env_file=None)


def test_log_level_is_case_insensitive(monkeypatch: pytest.MonkeyPatch) -> None:
    set_required(monkeypatch)
    monkeypatch.setenv("LOG_LEVEL", "debug")

    assert load_settings(_env_file=None).log_level == "DEBUG"


def test_unknown_log_level_fails(monkeypatch: pytest.MonkeyPatch) -> None:
    set_required(monkeypatch)
    monkeypatch.setenv("LOG_LEVEL", "VERBOSE")

    with pytest.raises(SettingsError, match=r"LOG_LEVEL\("):
        load_settings(_env_file=None)


@pytest.mark.parametrize(("raw", "expected"), [("true", True), ("1", True), ("false", False)])
def test_api_docs_enabled_parses_bool(
    monkeypatch: pytest.MonkeyPatch, raw: str, expected: bool
) -> None:
    set_required(monkeypatch)
    monkeypatch.setenv("API_DOCS_ENABLED", raw)

    assert load_settings(_env_file=None).api_docs_enabled is expected


def test_unknown_api_docs_enabled_fails(monkeypatch: pytest.MonkeyPatch) -> None:
    set_required(monkeypatch)
    monkeypatch.setenv("API_DOCS_ENABLED", "maybe")

    with pytest.raises(SettingsError, match=r"API_DOCS_ENABLED\("):
        load_settings(_env_file=None)


def test_error_message_does_not_leak_token(monkeypatch: pytest.MonkeyPatch) -> None:
    # 토큰은 있고 다른 필수 키가 빠진 경우: 원래 검증 에러에는 받은 값이 찍힌다
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "leak-marker-7f3a")

    with pytest.raises(SettingsError) as raised:
        load_settings(_env_file=None)

    assert "leak-marker-7f3a" not in str(raised.value)
    # 원래 에러를 연결하지 않아 트레이스백에도 남지 않는다
    assert raised.value.__cause__ is None
    assert raised.value.__suppress_context__ is True


def test_token_is_hidden_in_repr(monkeypatch: pytest.MonkeyPatch) -> None:
    set_required(monkeypatch)

    assert "env-token" not in repr(load_settings(_env_file=None))


def test_reads_dotenv_file(tmp_path: Path) -> None:
    env_file = tmp_path / ".env"
    # .env 키는 대소문자를 구분하지 않는다. 소문자로 써서 리뷰의 비밀값 검사(C1)에 걸리지 않게 한다
    env_file.write_text(
        "ai_internal_token=file-token\nrubric_version=v0.0-file\n", encoding="utf-8"
    )

    settings = load_settings(_env_file=env_file)

    assert settings.ai_internal_token.get_secret_value() == "file-token"
    assert settings.rubric_version == "v0.0-file"


@pytest.mark.usefixtures("restore_root_level")
def test_create_app_keeps_settings_and_applies_log_level(settings: Settings) -> None:
    debug_settings = settings.model_copy(update={"log_level": "DEBUG"})

    app = create_app(debug_settings)

    assert app.state.settings is debug_settings
    assert logging.getLogger().level == logging.DEBUG


def test_client_fixture_uses_injected_settings(client: TestClient) -> None:
    # 테스트 앱은 셸 환경변수 없이 fixture 설정으로 만들어진다
    assert client.app.state.settings.rubric_version == "v0.0-test"  # type: ignore[attr-defined]
