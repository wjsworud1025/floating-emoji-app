# 경쟁 서비스 분석서

조사일 2026-12-08 · Android 우선 · 공식 고객센터, 개발사 배포 페이지, 제품 발표 자료 기준

**가장 먼저 비교할 대상은 갤럭시의 삼성 키보드와 메신저 안의 사진 첨부 기능이다.** 삼성 키보드 사용자는 키보드를 그대로 쓰면서 자신의 사진으로 만든 스티커를 꺼낼 수 있다. Messenger도 대화 입력창에서 사진을 고르고 전송할 수 있다. 제품의 가치는 같은 개인 이미지·GIF 모음을 여러 메신저에서 열고, 원래 방에서 보내기 직전까지 걸리는 시간을 얼마나 줄이는지에 달려 있다. [삼성전자 사용 안내](https://www.samsung.com/us/support/answer/ANS10003677/) · [Meta 사진 첨부 안내](https://about.fb.com/news/2024/04/hd-photos-shared-albums-and-more-on-messenger/)

## 개인 이미지 재사용 및 플로팅 서비스

| 비교 대상 | 사용자가 하는 일 | 우리 서비스와의 접점과 차이 |
| --- | --- | --- |
| 네이버 스마트보드 · 국내 | 스마트보드 키보드에서 사진으로 MY 스티커를 만들어 최근 사용 목록에서 꺼낸다. 짤 기능도 제공한다. | 이미 스마트보드를 쓰는 사람에게는 추가 앱 없이 가능한 선택지다. 다른 키보드 사용자는 입력기를 바꿔야 한다. 개인 GIF 파일을 그대로 불러와 각 방의 첨부 초안으로 넘기는 동작은 미확인이다. [서비스 소개](https://help.naver.com/service/16933/contents/18329?lang=ko&osType=MOBILE) · [스티커 안내](https://help.naver.com/service/16933/contents/18608?lang=ko&osType=ANDROID) |
| 삼성 갤러리·삼성 키보드 · 국내 | 갤러리 사진의 피사체를 스티커로 저장하고 삼성 키보드의 스티커 목록에서 고른다. | 삼성 키보드가 기본인 사용자에게 강한 대체재다. 원본 전체와 움직이는 GIF를 같은 목록에서 재사용할 수 있는지, 대상 메신저에서 마지막 확인 단계가 있는지는 실측 대상이다. [삼성전자 사용 안내](https://www.samsung.com/us/support/answer/ANS10003677/) |
| Meme Book · 해외 | 반응 이미지를 기기에 모으고 이미지 전용 키보드로 전환해 선택한다. 이미지를 받지 않는 입력창에서는 복사 경로를 제공한다. 글자를 입력할 때 원래 키보드로 돌아간다. | 계정 없는 로컬 보관과 반복 재사용까지 겹치는 비교 대상이다. 키보드 전환 횟수와 이미지 선택 후 방 유지 여부를 비교한다. 개발사는 무료 8장·일회성 무제한 업그레이드를 안내한다. [개발사 Google Play 설명](https://play.google.com/store/apps/details?id=com.asukaapps.memekeyboard) |
| Microsoft SwiftKey · 해외 | SwiftKey 패널에서 갤러리 사진으로 스티커를 만들어 컬렉션에 보관한다. GIF는 별도 패널에서 검색한다. | 여러 입력 앱에서 접근하는 UX의 비교 대상이다. 검색형 GIF 지원이 개인 GIF 가져오기나 네 메신저의 첨부 대기 지원을 입증하지 않는다. [개인 스티커 안내](https://support.microsoft.com/en-us/swiftkey-keyboard/how-to-use-stickers-with-your-microsoft-swiftkey-keyboard) · [GIF 안내](https://support.microsoft.com/en-us/swiftkey-keyboard/how-to-add-and-search-for-gifs-in-microsoft-swiftkey-keyboard) |
| Stikly · 해외 | 선택한 앱에 캡처용 플로팅 버튼을 표시한다. 정적·움직이는 스티커를 묶고 Android 공유 또는 WhatsApp용 팩 내보내기를 제공한다. | 앱을 골라 버튼을 띄우는 사례다. 공식 설명에서 버튼은 캡처를 시작한다. 키보드 상단 정렬이나 현재 방 첨부를 확인할 수 있는 사례는 아니다. [개발사 Google Play 설명](https://play.google.com/store/apps/details?hl=en_US&id=com.follgramer.ttstickerswa) |

외부 보관함을 열어 복사·공유하는 방식의 비교 대상도 있다. Google 포토는 Android에서 사진의 피사체를 스티커로 만들고 복사하거나 다른 앱으로 공유하는 흐름을 제공한다. 이때 안내된 호환 앱 예시와 프로젝트의 네 개 후보는 다르다. [Google 포토 도움말](https://support.google.com/photos/answer/16504745?co=GENIE.Platform%3DAndroid&hl=EN)

## 초기 후보 메신저 안의 대체재

| 메신저 | 공식 자료로 확인한 기존 경험 | 같은 기기에서 비교할 과제 |
| --- | --- | --- |
| 카카오톡 | 이모티콘 플러스는 대화에 맞는 이모티콘을 추천하고 친구가 보낸 이모티콘을 눌러 쓸 수 있다. | 사용자 소유 PNG를 찾는 데 걸리는 시간은 대화방의 기본 앨범 첨부와 비교한다. 이모티콘샵 상품은 별도의 반응 표현 대안으로 본다. [카카오 이모티콘샵](https://e.kakao.com/my/product/001) |
| LINE | LINE Sticker Maker는 사진·동영상으로 스티커를 제작하고 심사 후 LINE에서 사용하는 경로를 제공한다. | 이미 보유한 LINE 스티커 재사용과 새 개인 GIF를 당장 첨부하는 과제를 나눠 측정한다. [LINE 공식 사용 안내](https://creator.line.me/en/stickermaker/) |
| Facebook Messenger | 대화 입력부에서 사진을 선택하고 사용자가 전송한다. 앱 내 GIF와 스티커도 제공한다. | 갤러리에서 자주 쓰는 사진을 찾는 시간과 보관함에서 같은 파일을 찾는 시간을 비교한다. 로컬 GIF의 수신 측 재생은 별도 확인한다. [Meta 사진 안내](https://about.fb.com/news/2024/04/hd-photos-shared-albums-and-more-on-messenger/) · [Meta GIF 안내](https://about.fb.com/news/2022/01/updates-to-end-to-end-encrypted-chats-messenger/) |
| Telegram | 대화 입력창의 스티커 패널에서 개인 사진을 스티커로 만들고 세트에 모아 다시 사용할 수 있다. | 이미 만든 세트의 재사용이 더 빠른지, 같은 원본을 두 번째 메신저에서도 쓰면 플로팅 보관함의 이점이 생기는지 비교한다. [Telegram 공식 발표](https://telegram.org/blog/sticker-maker) |

## 무엇이 확인됐고 무엇을 재야 하는가

**초기 지원 판정.** 플로팅 보관함에서 고른 파일이 기존 키보드를 유지한 채 원래 대화방의 첨부 대기에 들어가고, 사용자가 마지막 전송을 누르는 경로만 대상이다. 공유창에서 대화 상대를 다시 고르거나 복사 후 붙여넣는 사례는 비교 기록에 남긴다. 위 네 메신저 모두 우리 서비스의 실기기 지원 여부는 미검증이다.

공식 문서에도 시점과 경로를 구분할 이유가 있다. 네이버는 **2017년 6월 20일 기준**으로 스마트보드에서 Telegram·Messenger에 직접 전송하는 사례와 카카오톡에서 상대를 다시 고르는 사례를 소개한다. 이는 당시 입력기와 앱 조합에 관한 설명이다. 현재 버전에서 외부 플로팅 보관함이 첨부 대기까지 도달하는지는 다시 시험해야 한다. [네이버 스마트보드 Android 도움말](https://help.naver.com/service/16933/contents/18608?lang=ko&osType=ANDROID)

**차별화 가설.** 사용자가 여러 메신저에서 같은 개인 파일을 반복해서 쓸 때, 앱별 스티커 등록과 갤러리 검색을 한 번의 보관함 등록으로 줄일 수 있다. 확인한 공식 설명 중 임의의 기존 키보드 유지, 지정 메신저의 키보드 위 호출, 개인 원본 GIF, 현재 방 첨부 대기를 모두 입증하는 제품은 찾지 못했다. 조사 범위는 공개 자료에 한정되며 시장 규모와 수요는 아직 계량하지 않았다.

**사용자 과제 제안.** 2개 이상 메신저를 쓰는 Android 사용자 5명에게 본인 파일 대신 제공한 PNG·GIF를 사용하게 한다. 같은 파일을 두 대화방에서 재사용하면서 평소 경로와 후보 경로를 번갈아 수행한다. 파일을 처음 등록하는 시간과, 등록을 마친 뒤 입력창에서 시작해 첨부 대기에 도달하는 시간·탭 수를 나눠 기록한다. 방 재선택, 자동 전송, GIF 정지, 쓰던 글 소실은 각각 별도 실패로 기록한다. 소수 탐색 결과로 시장 수요를 추정하지 않는다.
