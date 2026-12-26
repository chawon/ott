# 배포 알림 운영

Argo CD의 알림 컨트롤러는 같은 Pod의 루프백 주소로 본문만 보낸다. 수신처를 지정하는 필드는 받지 않는다. 중계 컨테이너는 요청마다 전용 Secret을 읽어 고정된 Telegram API로 전송한다. 봇 URL과 응답 본문은 기록하지 않는다. 앱의 문의와 일일 보고는 기존 API에서 보낸다.

## 키 교체

1. 봇 소유자가 기존 키를 폐기하고 같은 봇의 새 키를 OCI Vault에 현재 버전으로 저장한다. 수신처는 별도로 관리한다. 실제 값은 Git·이슈·명령행 인수·로그에 남기지 않는다.
2. 아래 명령으로 동기화를 요청한다. 갱신 시각이 요청 이후이고 Ready 상태인지 확인한다. Ready만으로 새 버전 여부를 판단할 수 없다. 승인된 운영 환경에서 새 키의 봇 본인 조회가 성공하고 이전 키가 거부되는지 값 노출 없이 대조한다.

```sh
kubectl --context oke-prod -n ott annotate externalsecret ott-api-secrets force-sync="$(date +%s)" --overwrite
kubectl --context oke-prod -n ott get externalsecret ott-api-secrets -o jsonpath='{.status.refreshTime} {.status.conditions[0].reason}'
```

3. 두 네임스페이스의 Secret은 자동 복제되지 않는다. 저장소 루트에서 아래 작업을 실행한다. API는 시작할 때 환경변수를 읽으므로 새 버전일 때만 재시작한다.

```sh
python3 deploy/notifications/sync-secret.py --apply
python3 deploy/notifications/sync-secret.py
kubectl --context oke-prod -n ott rollout restart deployment/ott-api
kubectl --context oke-prod -n ott rollout status deployment/ott-api
```

4. Secret 일치 검사와 별도로 실행 중인 API 환경변수와 중계 컨테이너의 마운트가 갱신됐는지 값 출력 없이 확인한다. 투영 파일 갱신에는 시간이 걸릴 수 있다. 실제 알림은 승인받은 수신처와 횟수에 한해 확인한다. 실패하면 응답 유실 여부부터 확인하고 임의로 재전송하지 않는다.

## 설치와 업데이트

이 디렉터리와 [알림 설정](../argocd-notifications-cm.yaml)은 앱 자동 동기화 경로 밖에 있다. 전용 Secret을 먼저 준비한다. 컨트롤러를 재설치하거나 업그레이드하면 중계 컨테이너와 마운트가 유지되는지 대조한다.

```sh
node --test deploy/notifications/relay.test.mjs
kubectl --context oke-prod -n argocd create configmap ott-notification-relay --from-file=deploy/notifications/relay.mjs --dry-run=client -o yaml | kubectl --context oke-prod -n argocd apply --server-side --field-manager=ott-notifications -f -
kubectl --context oke-prod -n argocd patch deployment argocd-notifications-controller --type=strategic --patch-file deploy/notifications/sidecar.patch.yaml
```

코드만 교체한 경우에는 컨트롤러 Deployment를 재시작한다. 두 컨테이너가 준비되면 운영 메시지 형식과 트리거 차이를 대조하고 알림 경로만 반영한다. 구독 대상에는 고정 별칭 `ottline`을 사용한다. 대상 변경 시 이미 발송한 알림의 상태 키도 함께 이전해 중복을 막는다. 중계 오류가 발생하면 새 키를 유지하고 검증한 중계 코드로 복귀한다. 직접 발송 URL을 설정에 복사하지 않는다.
