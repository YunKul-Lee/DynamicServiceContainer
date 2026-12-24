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
