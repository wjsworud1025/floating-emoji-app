# Google Play 배포와 Android 권한 검토

**2026-12-08 KST · 문서 검토 결과 · 실기기 시험 및 Google Play 심사 전**

**첫 실험은 첨부부터 진행한다.** 사용자가 고른 이미지 한 개를 대화방 초안으로 전달할 수 있는지 먼저 확인한다. 첨부가 성립하면 키보드 감지를 위해 더 넓은 권한을 요청할 가치가 생긴다. 현재 제공된 정보로는 접근성 서비스 허용 여부와 앱 승인 결과를 확정할 수 없다. Google Play는 같은 기능을 더 좁은 API로 달성할 수 있으면 그 API를 사용하도록 요구한다. [Google Play 민감 권한 및 API 정책](https://support.google.com/googleplay/android-developer/answer/16558241?hl=en&rd=2)

## 기능별 판단

| 기능 | 확인된 제약 | 프로젝트에 적용할 제안 |
| --- | --- | --- |
| 메신저·키보드 창 감지 | 장애인 지원이 주목적일 때만 접근성 도구로 표시할 수 있다. 일반 편의 앱도 접근성 API를 사용할 수 있지만 별도 신고·동의·심사 대상이다. | 현재 기획에서 `isAccessibilityTool=true`를 설정하지 않는다. 창 종류·위치와 지원 앱 여부만 필요하다는 가설을 시험한다. 대화 내용, 수신자, 입력 문자열 수집, 전송 버튼 조작은 기능 범위에서 제외한다. [접근성 서비스 정책](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) |
| 키보드 상단 버튼 | 일반 앱의 `TYPE_APPLICATION_OVERLAY`는 IME 아래에 배치된다. 시스템은 위치나 가시성을 바꿀 수 있다. 이 유형에는 `SYSTEM_ALERT_WINDOW`와 사용자 설정 승인이 필요하다. 접근성 서비스의 전용 오버레이는 다른 창 유형이다. | 키보드 위쪽 **채팅 영역**을 시험한다. 일반 오버레이와 접근성 오버레이 중 실제로 사용하는 경로에 필요한 권한만 요청한다. 권한 철회나 영역 판별 실패 시 버튼을 숨긴다. 가려진 터치가 차단될 수 있으므로 핫키의 터치 영역을 실제 버튼 크기로 제한한다. [창 유형과 터치 전달](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_APPLICATION_OVERLAY) · [오버레이 설정](https://developer.android.com/reference/android/provider/Settings#canDrawOverlays(android.content.Context)) |
| 기본 보관함 | 앱은 내부 전용 저장소에 별도 저장소 권한 없이 접근할 수 있다. | 첫 실행 시 `filesDir/emoji`를 만든다. 개인 파일은 사용자가 시스템 선택기로 고른 항목만 복사한다. [Android 앱 전용 저장소](https://developer.android.com/training/data-storage/app-specific) |
| 메신저 발견·파일 인계 | 설치 앱 전체 목록은 민감 정보다. Android는 특정 패키지 또는 인텐트 서명에 한정한 조회와 단일 파일에 대한 임시 URI 권한을 지원한다. | 설치 여부 조회가 실제로 필요한 대상만 `<queries>`에 넣는다. 조회 결과만으로 현재 활성 대화방을 알 수는 없다. 공유 경로는 사용자가 고른 파일 한 건의 `content://` 읽기 권한만 제공한다. [패키지 가시성](https://developer.android.com/training/package-visibility/declaring) · [전체 앱 조회 정책](https://support.google.com/googleplay/android-developer/answer/10158779?hl=en) · [파일 공유](https://developer.android.com/training/secure-file-sharing) |
| 백그라운드 동작 | 별도 포그라운드 서비스(FGS)를 사용하는 Android 14 이상 타깃 앱은 적정 유형을 선언하고 Play Console에 신고한다. `specialUse`는 용도를 설명해야 한다. | 접근성 서비스 사용이 별도 FGS 도입을 뜻하지는 않는다. 상시 FGS가 필요한 설계로 변경할 때만 사용자에게 보이는 작업·중단 방법·서비스 유형을 검토한다. [FGS 유형과 Play 신고](https://developer.android.com/develop/background-work/services/fgs/service-types) |

## 접근성 경로를 선택할 경우

1. **실제 접근 범위를 측정한다.** 지원 메신저에서 키보드 여부와 경계를 구별하기 위해 선언한 서비스 기능, 수신할 수 있는 이벤트, 실제 읽는 필드, 보관·전송 유무를 각각 기록한다. 기기에서 더 넓은 이벤트가 전달된다면 설명문도 그 사실을 반영한다. [접근성 서비스 신고](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en)
2. **설정으로 보내기 전에 별도 동의를 받는다.** 자동 표시를 켜려는 순간에 접근 데이터, 사용 목적, 보관·공유 여부를 한 화면에 표시한다. ‘동의하고 설정 열기’와 ‘나중에’로 분기한다. 거절하면 저장소로 돌아가고, 재요청은 사용자가 다시 자동 표시를 선택할 때 한다. [인앱 고지와 동의 요건](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en)
3. **검토용 동영상을 만든다.** 앱 실행부터 고지 전문, 동의·시스템 설정 승인, 거절·재진입, 실제 버튼 표시와 사용까지 테스트 계정으로 촬영한다. 스토어 설명과 신고서의 기능·접근 범위를 영상과 맞추고, 구현이 바뀌면 신고 내용을 갱신한다. [신고 동영상 가이드](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en)

프로젝트에서 접근성으로 대화창의 첨부·전송 조작을 자동화하는 방식은 채택 보류를 제안한다. 사용자가 최종 전송한다는 제품 원칙을 지키고, 접근성 권한을 키보드 감지에만 써도 되는지 독립적으로 판단할 수 있다. 정책은 일반 앱의 자율적인 판단·실행을 금지하며 정해진 규칙에 따른 동작을 일률적으로 금지하지는 않는다. 실제 동작과 승인 여부는 별개다. [자동화에 관한 Google Play 설명](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en)

카카오톡에서 수동 이미지 붙여넣기를 확인한 뒤 접근성 입력 연결을 시험한다면 고지는 **창 감지·위치 확인 외에 활성 편집기에 붙여넣기를 요청하고 시스템 클립보드를 교체하는 동작**까지 다뤄야 한다. 기존 클립을 읽거나 저장하지 않는 설계를 검토한다. 클립보드는 앱 전용 저장소와 접근 범위가 다르므로 데이터를 넘겨받는 곳이 메신저 한 곳뿐이라고 안내하기 전에 키보드와 시스템 클립보드의 실제 노출도 확인한다. [Android 클립보드](https://developer.android.com/develop/ui/views/touch-and-input/copy-paste) · [첨부 PoC](05-attachment-poc.md)

## 데이터 흐름과 사용자 약속

| 데이터 흐름 | 설계 초안 | 출시 증빙 |
| --- | --- | --- |
| 선택 파일 → 기본 보관함 | 앱 전용 폴더에 복사한 파일에서 목록과 썸네일을 읽는다. | 앱 삭제 시 사본이 삭제된다고 안내하고 원본 보존을 확인한다. 기기 내 보관 방침에 맞춰 APK의 자동 백업 제외 설정도 검증한다. [Android 앱 전용 저장소](https://developer.android.com/training/data-storage/app-specific) |
| 창·패키지 메타데이터 → 표시 판단 | 가능한 최소 정보를 메모리에서만 비교한다. 채팅 내용·상대 이름·사용 이력은 로그 항목에서 제외한다. | 오류·분석 SDK, 시스템 로그에 넣는 값, 네트워크 전송, 병합된 매니페스트를 릴리스 빌드에서 대조한다. 기기 내부에서만 처리한 데이터는 Play 데이터 보안 양식의 수집 범위에서 제외될 수 있다. [데이터 보안 정의](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en) |
| 선택한 파일 → 수신 메신저 | 사용자가 선택 화면에서 전달 대상을 알 수 있게 한다. 전송 취소 시 메신저가 이미 읽거나 복사한 파일까지 회수할 수 있다고 안내하지 않는다. | 기기 안에서 다른 앱으로 넘기는 경우도 Play의 공유 정의에 들어간다. 사용자가 직접 시작했고 공유를 합리적으로 예상할 수 있는 경우 신고 예외가 있는지 실제 화면과 흐름별로 판정한다. [데이터 보안의 공유 예외](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en) |

## 공개 출시 전 판단 항목

1. **지원 범위** — 지정 폴더의 JPEG/JPG·GIF·PNG가 모두 동일 대화방 초안으로 직접 첨부되고 GIF 재생과 사용자 최종 전송을 확인한 메신저만 초기 지원 목록에 올린다. 공유 메뉴에서 수신자를 다시 고르거나 메신저의 파일 선택기에서 시작해야 하면 해당 결과는 비교용 실험으로 기록하고 초기 지원에서 제외한다.
2. **권한과 심사** — 최종 매니페스트에서 광범위한 저장소·앱 목록 권한 유입을 점검한다. 접근성 사용 시 기능상 필요성, 별도 고지·동의, 신고서와 동영상을 준비하고 심사 결과를 확인한다. 거절 시 사유를 기록하고 더 좁은 경로의 제품 가치와 범위를 사용자와 재검토한다. [민감 권한 정책](https://support.google.com/googleplay/android-developer/answer/16558241?hl=en&rd=2)
3. **개인정보 공개** — Play Console에 공개 접근 가능한 개인정보처리방침 웹 링크를 두고 앱 안에도 방침 또는 링크를 제공한다. 담당자 연락처, 접근·이용·공유, 삭제·보유 기간 및 보호 조치를 담는다. SDK를 포함한 실제 데이터 흐름으로 데이터 보안 양식을 작성한다. [사용자 데이터 정책](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en)
4. **대상 API** — 공식 안내의 2026년 8월 31일 기준 일반 휴대폰 신규 앱 제출 요건은 Android 16(API 36) 이상이다. 지원 최저 Android 버전은 호환성 실험 후 별도로 정한다. 제출 당일 콘솔 기준을 한 번 더 확인한다. [대상 API 수준 요건](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en-en)
5. **일정 조건** — 2023년 11월 13일 이후 개설한 개인 개발자 계정이면 프로덕션 접근 신청 전에 최소 12명이 연속 14일 이상 참여한 비공개 테스트 요건이 적용된다. 계정 유형을 확인한 뒤 공개 일정에 반영한다. [신규 개인 계정 테스트 요건](https://support.google.com/googleplay/android-developer/answer/14151465)
