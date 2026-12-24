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

## 릴리즈
모든 모듈을 같은 버전으로 함께 릴리즈합니다. `master`에서 태그를 푸시하면 GitHub Actions가 테스트한 뒤 WAR와 jar를 첨부한 GitHub Release를 만듭니다.

```bash
git tag v0.1.0
git push origin v0.1.0
```

- 결과물의 버전은 태그에서 정해집니다. 릴리즈하려고 `pom.xml`을 고칠 필요는 없습니다.
- `v0.2.0-rc.1`처럼 `-`가 붙은 태그는 시험판(pre-release)으로 표시됩니다.
- 릴리즈한 뒤에는 `pom.xml`의 버전을 다음 개발 버전으로 올립니다.

  ```bash
  ./mvnw org.codehaus.mojo:versions-maven-plugin:2.26.0:set -DnewVersion=0.2.0-SNAPSHOT -DprocessAllModules=true -DgenerateBackupPoms=false
  ```
