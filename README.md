# 알림 비서 (스마트 알림 비서 앱)

수업 공지·팀 메시지 알림에서 할 일과 기한을 추출하고, 사용자가 검토한 뒤 할 일로 저장하는 Android 앱 (Kotlin, XML).

## 실행 방법 (Android Studio)

1. Android Studio → **Open** → 이 폴더(`AI-Manager_Mobile`) 선택 → Gradle Sync 완료 대기
2. 상단 기기 선택에서 AVD(예: Pixel_2, API 34) 또는 실제 기기 선택 → ▶ Run `app`
3. 첫 실행 시 **알림 권한 허용** → 상단 주황 배너의 **허용** → ‘알림 비서’ 알림 접근 허용

- 빌드 구성: AGP 8.13 · Gradle 9.5.1 · Kotlin 2.0.21 · Room 2.6.1(KSP) · compileSdk/targetSdk 34 · minSdk 26
- Gradle JDK는 Studio 기본(JBR)이나 JDK 21 모두 동작합니다.
- 명령줄: `gradlew assembleDebug`, 분석기 단위 테스트: `gradlew testDebugUnitTest`

## 시연 순서

| 단계 | 조작 | 확인할 것 |
| --- | --- | --- |
| 1 | 알림함 → **테스트 알림** → ‘과제 제출’ → **알림 보내기** | 실제 알림이 뜨고, 알림함 카드가 잠깐 강조됨: `운영체제 과제 제출` · `12월 1일 18:00` · `제출` |
| 2 | ‘팀 회의’, ‘검토 요청’ 예시 전송 | `팀 회의` · `내일 15:00` · `일정`, `발표 자료 검토` · `기한 없음` · `요청` / 분류 칩 필터 |
| 3 | 과제 카드 탭 → 검토 화면 | 원문(누르면 펼침)과 자동 입력된 제목·분류·기한 확인·수정. 기한이 없으면 직접 입력 또는 오늘·내일·이번 주 금요일 선택 |
| 4 | **할 일로 저장** | SQLite 저장 → 할 일 탭 (기한별 묶음, D-day) |
| 5 | 알림함의 ‘팀 회의’ 카드에서 **바로 등록** | 검토 화면 없이 저장 (분류와 기한이 모두 있는 카드에만 표시) |
| 6 | 할 일의 상태 표시 탭 → 상태 선택 | `시작 전` / `진행 중` / `완료`, 완료한 일은 아래 ‘완료’ 묶음에 접힘 |
| 7 | ⋮ → **캘린더에 추가** (또는 검토 화면의 **저장하고 캘린더에 추가**) | 캘린더 앱 등록 화면에 제목·시간 전달 → 사용자가 저장 |
| 8 | **테스트 알림** → **더 보기** → ‘마감 연장 (갱신)’ 전송 | 같은 알림 ID로 갱신 → 카드에 `갱신 1회`, `등록 후 변경됨` / 저장된 할 일은 자동 변경 안 됨 → 편집 화면에서 바뀐 기한을 보고 **적용** → **변경 저장** |
| 9 | 앱 종료 후 재실행 | 할 일과 상태 유지 |
| 10 | 설정(톱니바퀴) → **설정에서 해제하기** → 알림 접근 해제 | 메인 화면에 배너 표시, 알림 수집 중단 |

- 알림함의 알림은 좌우로 밀거나 길게 눌러 삭제하며, 되돌릴 수 있습니다.
- 할 일이 5개 이상이면 할 일 탭에 검색창이 나타납니다.

> AVD의 Google Calendar는 일정 저장에 Google 계정 로그인이 필요합니다. 시연 전 캘린더 앱을 한 번 열어 로그인(또는 계정 없이 사용 가능한 캘린더 앱 설치)해 두세요.

## 구조

```
app/src/main/java/com/smartnoti/assistant/
├─ analysis/NotificationAnalyzer.kt   규칙 기반 분류·제목·기한 추출 (외부 AI API 없음)
├─ service/NotiListenerService.kt     NotificationListenerService – 선택한 앱 알림 수집
├─ data/                              Room(SQLite): candidates(알림 후보) / tasks(할 일) 분리 저장
├─ ui/MainActivity.kt                 알림함·할 일 탭 (Fragment), 하단 내비게이션(가로 화면은 왼쪽 레일)
├─ ui/ReviewActivity.kt               등록 검토·편집 (명시적 Intent + ID 전달, 날짜/시간 선택기)
├─ ui/SettingsActivity.kt             권한 상태, 수집 대상 앱 선택, 테스트 알림
└─ util/CalendarHelper.kt             Intent.ACTION_INSERT + CalendarContract
```
