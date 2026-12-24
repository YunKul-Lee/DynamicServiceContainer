# DynamicServiceContainer
JVM Hot Deploy Container

감시 디렉터리의 jar가 바뀌면 서버를 재시작하지 않고 새 Spring 컨텍스트로 교체합니다.

## 요구 사항
- Java 21 이상
- Servlet 6.1 컨테이너 (Tomcat 11 이상)

## 빌드
```bash
./mvnw verify
```

`wheel-sample`의 jar는 `wheel-webmvc-warbase/deploy-jar`로 복사됩니다.
다른 곳으로 복사하려면 `-Dwheel.deploy.dir=/path/to/deploy-jar`를 붙입니다.

## 실행
`wheel-webmvc-warbase/target/*.war`를 Tomcat에 배포하고, JVM 옵션으로 경로를 지정합니다.
감시 디렉터리는 서버를 시작하기 전에 있어야 합니다.

| 시스템 속성 | 의미 | 기본값 |
|---|---|---|
| `wheel.srcJarDirectory` | 감시할 jar 디렉터리 | `${user.dir}/deploy-jar` |
| `wheel.destJarBaseDirectory` | 버전별 jar 사본을 둘 디렉터리 | `${user.dir}/deploy-jar/wheel` |

## 배포할 때의 동작
- 감시 디렉터리의 jar를 추가하거나 교체하거나 삭제하면 모든 jar를 새로 로드해 전환합니다.
- jar에는 `wheel-config/applicationContext*.xml` 설정이 하나 이상 있어야 합니다. 여러 jar를 함께 둘 때는 그중 하나에만 있어도 됩니다.
- jar가 손상됐거나 설정이 없거나 로드에 실패하면, 원인을 로그에 남기고 현재 버전을 유지합니다.
- 실행 중에 jar를 모두 삭제해도 현재 버전을 유지합니다. 마지막 기능까지 내리려면 서버를 종료하세요.

## Docker에서 사용하기
이미지 만들기, 기능 jar 배포, NAS 연결, Spring Boot 앱 적용 방법은 [docs/docker.md](docs/docker.md)를 참고하세요.

## 릴리즈
모든 모듈을 같은 버전으로 함께 릴리즈합니다. `master`에서 태그를 푸시하면 GitHub Actions가 테스트한 뒤 WAR와 jar를 첨부한 GitHub Release를 만듭니다.

```bash
git tag v0.1.0
git push origin v0.1.0
```

- 결과물의 버전은 태그에서 정해집니다. 릴리즈하려고 `pom.xml`을 고칠 필요는 없습니다.
- `v0.2.0-rc.1`처럼 `-`가 붙은 태그는 시험판(pre-release)으로 표시됩니다.
- 정식 릴리즈가 끝나면 `pom.xml`을 다음 개발 버전으로 올리는 PR이 자동으로 만들어집니다. 예를 들어 `v1.2.3`을 릴리즈하면 `1.3.0-SNAPSHOT`이 됩니다. 봇이 만든 PR은 검사가 승인 대기로 멈추므로, PR에서 **Approve workflows to run**을 누르고 `verify`가 통과하면 병합하세요.
- 시험판이거나 `master`의 버전이 이미 더 높으면 PR을 만들지 않습니다.
- 이 단계만 실패했다면 Actions의 `Next development version`을 릴리즈한 버전 번호로 직접 실행합니다.
