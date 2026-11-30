# 알림 비서

내 할 일과 구글 캘린더 일정을 한곳에서 관리하고, 매일 아침 **오늘 꼭 해야 할 일을 1, 2, 3… 순서로** 알려 주는 Android 앱 (Kotlin, XML).

## 실행 방법 (Android Studio)

1. Android Studio → **Open** → 이 폴더(`AI-Manager_Mobile`) 선택 → Gradle Sync 완료 대기
2. 상단 기기 선택에서 AVD(예: Pixel_2, API 34) 또는 실제 기기 선택 → ▶ Run `app`
3. 첫 실행 시 **알림 권한 허용** (아침 브리핑용)

- 빌드 구성: AGP 8.13 · Gradle 9.5.1 · Kotlin 2.0.21 · Room 2.6.1(KSP) · compileSdk/targetSdk 34 · minSdk 26
- Gradle JDK는 Android Studio에 들어 있는 JDK(`Android Studio\jbr`)를 사용하세요. JRE(예: VS Code Java 확장의 JRE)는 `jlink` 가 없어 빌드가 실패합니다.
- 명령줄: `gradlew assembleDebug`, 단위 테스트: `gradlew testDebugUnitTest`
- 구글 캘린더 일정은 기기(에뮬레이터)에 로그인한 Google 계정이 동기화해 둔 것을 읽습니다. 에뮬레이터 시간대는 서울로 맞춰 두세요(D-day·오늘 계산 기준).

## 시연 순서

| 단계 | 조작 | 확인할 것 |
| --- | --- | --- |
| 1 | **할 일** 탭 → **할 일 추가** → 제목·분류·기한·장소 입력 → **할 일로 저장** | SQLite 저장 → 할 일 탭에 표시 (명시적 Intent 로 편집 화면 이동) |
| 2 | 할 일 탭 **달력** 보기 | 기한 날짜에 할 일 표시. 날짜를 누르면 그날의 할 일과 구글 캘린더 일정 |
| 3 | 할 일 탭 **목록** 보기 | 할 일(기한순, D-day)과 앞으로 2주의 구글 캘린더 일정이 시간순으로 함께 |
| 4 | 할 일의 상태 표시 탭 → 상태 선택 | `시작 전` / `진행 중` / `완료` |
| 5 | ⋮ → **캘린더에 추가** (또는 편집 화면의 **저장하고 캘린더에 추가**) | 캘린더 앱 등록 화면에 제목·시간 전달 → 사용자가 저장 |
| 6 | **오늘** 탭 → 카드의 ≡ 를 끌어 순서 바꾸기 | 1, 2, 3 순번이 다시 매겨지고, 앱을 다시 켜도 유지 (SQLite `plan_order`) |
| 7 | 오늘 탭 → **지금 받기** | 아침 브리핑 알림이 바로 옴. 누르면 오늘 탭으로 |
| 8 | 앱 종료 후 재실행 | 할 일과 상태 유지 |
| 9 | 설정(톱니바퀴) | 알림 발송·캘린더 읽기 권한 상태와 허용 버튼 |

- 할 일은 확인 창을 거쳐 삭제합니다.
- 달력에서 날짜를 고른 뒤 **할 일 추가**를 누르면 그 날짜가 기한으로 채워집니다.
- 구글 캘린더 일정은 읽기 전용이며, 누르면 캘린더 앱에서 열립니다. 권한이 없으면 달력·오늘 탭의 **연결** 안내나 설정에서 허용하세요.

## 오늘 탭과 아침 브리핑

- 첫 화면 **오늘** 탭에 오늘 할 일과 캘린더 일정이 **한 줄의 순번 카드**로 정리됩니다. 시간이 지나도 카드 모양·문구는 바뀌지 않습니다.
- **완료 체크**: 카드 맨 오른쪽 체크박스로 완료 여부만 표시합니다. 완료해도 목록에서 빠지지 않고, 다시 누르면 해제됩니다.
  - 내 할 일은 할 일의 상태(`완료`)로, 캘린더 일정은 SQLite `plan_check` 표에 날짜별로 저장합니다.
- 처음(자동) 순서: **기한 지난 일(어제 이전 기한) → 시간 약속(시작 시각 순) → 오늘 마감 → 종일 일정**
  - 시간 약속: 구글 캘린더의 시간 일정, ‘일정’ 분류에 시각이 있는 할 일
  - 오늘 마감: 진행 중인 일 → 마감 시각이 이른 일 → 제출 > 요청 > 일정 > 일반
- **우선순위 직접 바꾸기**: 카드 오른쪽 ≡ 손잡이를 끌거나 카드를 길게 눌러 끌면 순서가 바뀌고 번호가 다시 매겨집니다.
  - 바꾼 순서는 SQLite `plan_order` 표에 날짜별로 저장되어 앱을 다시 켜도 유지됩니다.
  - 나중에 새로 생긴 할 일·일정은 자동 순서의 자리에 끼워 넣고, 내가 정한 순서는 그대로 둡니다.
  - **자동 순서로** 버튼으로 처음 순서로 돌릴 수 있습니다 (되돌리기 가능).
- 매일 **08:00**(오늘 탭에서 시간 변경·끄기)에 **내가 정한 순서 그대로**, 완료 체크하지 않은 일을 알림 한 개로 보냅니다. AlarmManager 로 예약하고 `BriefingReceiver`(BroadcastReceiver)가 받아 알림을 보냅니다. 재부팅·앱 업데이트·시간 변경 후에도 다시 예약합니다.

## 구조

```
app/src/main/java/com/smartnoti/assistant/
├─ data/                       Room(SQLite): tasks(할 일) · plan_order(오늘 순서) · plan_check(일정 완료 체크) · DAO · Repository
├─ briefing/DailyPlanner.kt    오늘 계획 순서 정하기
├─ briefing/Briefing.kt        아침 브리핑 알람 예약·알림, BriefingReceiver (BroadcastReceiver)
├─ ui/MainActivity.kt          오늘·할 일 탭 (Fragment), 하단 내비게이션
├─ ui/TodayFragment.kt         오늘 탭: 순번 매긴 오늘 계획, 끌어서 순서 바꾸기(ItemTouchHelper)
├─ ui/TasksFragment.kt         할 일 탭: 달력 / 목록 보기
├─ ui/ReviewActivity.kt        할 일 추가·편집 (명시적 Intent + ID 전달, 날짜/시간 선택기)
├─ ui/SettingsActivity.kt      알림 발송·캘린더 읽기 권한
├─ util/DeviceCalendar.kt      기기 캘린더(구글 캘린더) 일정 읽기 – CalendarContract
└─ util/CalendarHelper.kt      캘린더 앱에 일정 추가 – Intent.ACTION_INSERT
```
