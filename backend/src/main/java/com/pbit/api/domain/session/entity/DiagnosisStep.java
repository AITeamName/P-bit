package com.pbit.api.domain.session.entity;

// 진단 세션이 어디까지 왔는지. 컬럼에 두지 않고 저장된 이벤트·기록으로 판단한다
public enum DiagnosisStep {
	// 정상 판정된 첫 입력이 아직 없다 (degraded 판정은 다시 제출한다)
	STARTED,
	// 첫 입력 판정 완료. After 조립 차례
	ANALYZED,
	// After 조립 완료. 선호 선택 차례
	ASSEMBLED,
	// 선호·결과 저장 완료. 완료 처리 차례
	PREFERRED
}
