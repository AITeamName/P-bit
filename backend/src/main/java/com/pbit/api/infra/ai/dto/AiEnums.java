package com.pbit.api.infra.ai.dto;

import com.fasterxml.jackson.annotation.JsonValue;

// AI 서버와 주고받는 열거형 (interfaces.md 7.2). AI 서버 표기는 소문자다
// 모르는 값이 오면 기본값으로 바꾸지 않고 응답 해석 실패로 처리한다 (interfaces.md 3.8)
// Spring·DB 열거형으로 바꾸는 일은 이 값을 쓰는 서비스에서 한다
public final class AiEnums {

	private AiEnums() {
	}

	public enum Mode {
		DIAGNOSE, REVIEW, RETROSPECT;

		@JsonValue
		public String value() {
			return name().toLowerCase();
		}
	}

	public enum Channel {
		SIDEBAR, WEB;

		@JsonValue
		public String value() {
			return name().toLowerCase();
		}
	}

	public enum Domain {
		MARKETING, STUDY, CODING, CREATIVE, ETC;

		@JsonValue
		public String value() {
			return name().toLowerCase();
		}
	}

	public enum Language {
		KO;

		@JsonValue
		public String value() {
			return name().toLowerCase();
		}
	}

	// 자가 신고 레벨. Spring·DB 표기는 이름 그대로 (BEGINNER 등)
	public enum SelfReportedLevel {
		BEGINNER, INTERMEDIATE, ADVANCED;

		@JsonValue
		public String value() {
			return name().toLowerCase();
		}
	}

	// 측정 레벨. Spring·DB 표기는 대문자 변환이 아니라 대응표로 바꾼다 (interfaces.md 7.2)
	public enum MeasuredLevel {
		BEGINNER("LV1"), INTERMEDIATE("LV2"), ADVANCED("LV3");

		private final String levelCode;

		MeasuredLevel(String levelCode) {
			this.levelCode = levelCode;
		}

		@JsonValue
		public String value() {
			return name().toLowerCase();
		}

		// DB 저장값 (LV1 · LV2 · LV3)
		public String levelCode() {
			return levelCode;
		}
	}

	public enum AfterAuthoredBy {
		SYSTEM_ASSEMBLED, USER_REWRITTEN, ASSEMBLY_FAILED;

		@JsonValue
		public String value() {
			return name().toLowerCase();
		}
	}

	public enum DrilldownInputType {
		CHOICE, FREE_TEXT;

		@JsonValue
		public String value() {
			return name().toLowerCase();
		}
	}

}
