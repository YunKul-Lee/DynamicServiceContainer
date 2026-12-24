# Docker에서 사용하기

서버 이미지는 그대로 두고, 볼륨에 있는 기능 jar만 바꿔 컨테이너 재시작 없이 배포하는 방법입니다.

## 이 방식이 맞는지 먼저 확인하세요

| 상황 | 권장 |
|---|---|
| 컨테이너를 여러 개 띄우고 하나씩 교체할 수 있음 | 기능까지 이미지에 담아 롤링 배포. 버전 추적과 되돌리기가 더 쉽습니다 |
| 컨테이너가 하나이거나 재시작이 어려움 | wheel |
| 기동이 오래 걸리는 서버에서 일부 기능만 자주 바뀜 | wheel |
| 고객사나 현장마다 다른 기능을 붙임 | wheel |

wheel을 쓰면 실행 중인 코드가 이미지 태그만으로 정해지지 않습니다. 어떤 jar를 언제 배포했는지 따로 기록해 두세요.

## 구성

```text
컨테이너 이미지                 거의 안 바뀌는 것
 └─ Java 21, Tomcat 11, wheel, Spring

/deploy (볼륨, 읽기 전용)       자주 바뀌는 것
 └─ order.jar, user.jar ...

/var/wheel/loads (컨테이너 안)  wheel이 만드는 jar 사본
```

wheel은 `/deploy`의 jar를 직접 실행하지 않고 `/var/wheel/loads`에 복사한 뒤 로드합니다. 그래서 `/deploy`는 읽기 전용이어도 되고, 사본 디렉터리는 컨테이너마다 따로 있어야 합니다.

## 빠른 시작

저장소 루트에서 이미지를 만들고 실행합니다.

```bash
docker compose -f docker/compose.yaml up -d --build
```

샘플 jar를 빌드해 배포합니다.

```bash
./mvnw -DskipTests package
cp wheel-sample/target/wheel-sample-*.jar docker/deploy/sample.jar.tmp
mv docker/deploy/sample.jar.tmp docker/deploy/sample.jar
```

몇 초 뒤 확인합니다.

```bash
curl http://localhost:8080/hello
```

포트가 겹치면 `WHEEL_PORT=9090 docker compose ...`처럼 바꿀 수 있습니다.

## 기능 jar 만들기

기능은 서버와 별도의 Maven 프로젝트(모듈)로 만듭니다. 외부 라이브러리는 평소처럼 `pom.xml`에 추가하고, 라이브러리까지 합친 jar 하나로 빌드합니다.

```xml
<dependencies>
    <!-- 서버에 이미 있는 것은 provided -->
    <dependency>
        <groupId>org.springframework</groupId>
        <artifactId>spring-webmvc</artifactId>
        <version>7.1.1</version>
        <scope>provided</scope>
    </dependency>
    <!-- 이 기능이 쓰는 라이브러리 -->
    <dependency>
        <groupId>org.apache.commons</groupId>
        <artifactId>commons-lang3</artifactId>
        <version>3.18.0</version>
    </dependency>
</dependencies>

<build>
    <plugins>
        <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-shade-plugin</artifactId>
            <version>3.6.2</version>
            <executions>
                <execution>
                    <phase>package</phase>
                    <goals><goal>shade</goal></goals>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

jar에는 `wheel-config/applicationContext-<이름>.xml` 설정이 필요합니다. [샘플 설정](../wheel-sample/src/main/resources/wheel-config/applicationContext-sample.xml)을 참고하세요.

- 서버와 기능에 같은 라이브러리가 있으면 서버 쪽 버전이 쓰입니다. 서버 이미지는 가볍게 유지하세요.
- Spring Boot 실행 jar는 넣을 수 없습니다. 클래스가 `BOOT-INF` 안에 있어 wheel이 찾지 못합니다.

## 배포와 되돌리기

| 하고 싶은 일 | 방법 |
|---|---|
| 추가·교체 | 다른 이름으로 복사한 뒤 `.jar`로 이름 변경 |
| 되돌리기 | 이전 jar를 같은 방법으로 다시 배포 |
| 일부 기능 제거 | 해당 jar 삭제 |
| 모든 기능 중지 | 컨테이너 중지. jar를 모두 지워도 마지막 버전이 계속 응답합니다 |

- `app.jar`를 바로 덮어쓰면 복사가 끝나기 전 파일이 감지될 수 있습니다. 이때는 로드에 실패하고 기존 버전을 유지하다가, 복사가 끝나면 다시 로드합니다.
- 파일 이름은 `order.jar`처럼 고정하세요. `order-1.jar`와 `order-2.jar`가 함께 있으면 어느 쪽이 쓰일지 보장되지 않습니다.
- 한 디렉터리의 jar는 한 묶음입니다. 하나만 바꿔도 전부 새로 로드되고, 메모리에 있던 캐시 같은 상태는 사라집니다.

배포가 반영됐는지는 로그로 확인합니다.

```bash
docker compose -f docker/compose.yaml logs --tail 50 wheel
```

`Succeeded to load`가 나오면 성공, `Failed to load`나 `Failed to check changes`가 나오면 바로 아래에 원인이 있습니다.

## NAS의 디렉터리를 감시하기

wheel은 파일 변경 알림에 의존하지 않고 2초마다 목록과 수정 시각을 확인하므로 NAS에서도 쓸 수 있습니다. [compose.nas.yaml](../docker/compose.nas.yaml)이 로컬 디렉터리 대신 NFS를 연결합니다.

```bash
export NAS_ADDR=192.168.0.10
export NAS_PATH=/volume1/wheel/deploy
docker compose -f docker/compose.yaml -f docker/compose.nas.yaml up -d
```

- **컨테이너보다 NAS가 먼저 준비돼 있어야 합니다.** 볼륨을 연결하지 못하면 컨테이너가 시작되지 않습니다.
- 호스트에 마운트한 NAS 디렉터리를 바인드 마운트로 넘기는 방식은 권하지 않습니다. NAS가 늦게 연결되면 컨테이너에는 빈 디렉터리가 계속 보일 수 있습니다.
- `actimeo=3`은 NFS가 파일 정보를 캐시하는 시간(초)입니다. 이 값만큼 반영이 늦어질 수 있습니다. NFS로 올린 jar는 시험에서 2초 안에 반영됐지만, NAS 장비의 캐시 설정에 따라 다를 수 있습니다.
- `soft`는 NAS가 응답하지 않을 때 무한정 기다리지 않고 오류로 처리하게 합니다. 읽기 전용으로 연결하므로 함께 쓸 수 있습니다.
- 이미 로드한 기능은 컨테이너 안의 사본으로 동작하므로, NAS가 끊겨도 기존 버전이 계속 응답하고 다시 연결되면 감시를 이어 갑니다. 단, NAS가 끊긴 동안에는 컨테이너를 새로 시작할 수 없습니다.

## Spring Boot 앱에 적용하기

WAR 대신 직접 만든 Spring Boot 앱을 서버로 쓸 수 있습니다. Spring 7.1을 쓰는 Spring Boot 4.2.1에서 확인했습니다.

1. `./mvnw install`로 wheel을 로컬 Maven 저장소에 설치하고, Boot 앱에 `org.wheel:wheel-context`와 `org.wheel:wheel-mvc`를 추가합니다.
2. [dispatcher-servlet.xml](../wheel-webmvc-warbase/src/main/webapp/WEB-INF/dispatcher-servlet.xml)을 `src/main/resources/wheel-servlet.xml`로 복사합니다.
3. 서블릿을 등록합니다.

```java
@Bean
ServletRegistrationBean<WheelDispatcherServlet> wheelServlet() {
    var servlet = new WheelDispatcherServlet();
    servlet.setContextConfigLocation("classpath:wheel-servlet.xml");
    var registration = new ServletRegistrationBean<>(servlet, "/wheel/*");
    registration.setName("wheel");
    registration.setLoadOnStartup(1);
    return registration;
}
```

```dockerfile
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 wheel && mkdir -p /deploy /var/wheel/loads && chown -R wheel /var/wheel
COPY target/app.jar /app.jar
USER wheel
ENTRYPOINT ["java", "-Dwheel.srcJarDirectory=/deploy", "-Dwheel.destJarBaseDirectory=/var/wheel/loads", "-jar", "/app.jar"]
```

- 기능은 `/wheel/*` 아래에서 응답합니다.
- **Boot 앱의 컨트롤러도 `/wheel/*`로 열립니다.** `/admin/**`을 막아 두었다면 `/wheel/admin/**`에도 같은 제한을 거세요.
- 기능별로 따로 교체하려면 서블릿, 설정 파일, 감시 디렉터리를 각각 만들어 `/order/*`, `/user/*`처럼 나눠 등록합니다.

## 컨테이너를 여러 개 띄울 때

- 모든 컨테이너가 같은 볼륨을 읽어도 됩니다. 사본 디렉터리는 공유하지 마세요.
- 컨테이너마다 따로 감지하므로, 몇 초 동안 이전 버전과 새 버전이 함께 응답합니다. 두 버전이 함께 떠 있어도 문제없도록 API와 DB 변경을 준비하세요.
- Kubernetes에서도 원리는 같습니다. 여러 노드가 읽을 수 있는 볼륨(`ReadOnlyMany` 또는 `ReadWriteMany`)을 `/deploy`에 읽기 전용으로, `emptyDir`를 `/var/wheel/loads`에 연결합니다. 이 구성은 시험하지 않았습니다.

## wheel이나 Spring을 업데이트할 때

감시 디렉터리로는 바꿀 수 없습니다. 이미지를 새로 만들어 컨테이너를 교체하세요. 보안 패치도 마찬가지이므로, 이미지를 정기적으로 다시 빌드하는 절차가 필요합니다.

```bash
docker compose -f docker/compose.yaml build --pull
docker compose -f docker/compose.yaml up -d
```

## 운영할 때 주의할 점

- **권한:** `/deploy`에 쓸 수 있는 사람은 컨테이너 안에서 코드를 실행할 수 있습니다. 쓰기 권한을 배포 담당자나 배포 시스템으로 제한하세요. 이미지는 root가 아닌 `wheel` 사용자(UID 10001)로 실행되므로, jar는 이 사용자가 읽을 수 있어야 합니다.
- **디스크:** 로드할 때마다 `/var/wheel/loads`에 사본이 쌓이고 자동으로 지워지지 않습니다. 컨테이너를 새로 만들면 비워집니다.
- **상태 확인:** 서버가 떠 있는지와 기능이 정상인지는 다릅니다. 헬스 체크는 기능 jar가 제공하는 주소로 거는 편이 정확합니다.

## 문제 해결

| 증상 | 확인할 것 |
|---|---|
| jar를 바꿔도 그대로임 | 로그에 `Failed to load`가 있는지, 파일 이름이 `.jar`로 끝나는지, 하위 디렉터리에 넣지 않았는지 |
| `No config file found` | jar에 `wheel-config/applicationContext*.xml`이 있는지 |
| `Can't read jar file` | 업로드가 끝났는지, 파일이 손상되지 않았는지 |
| `Failed to check changes`와 `Cannot read the array length` | 감시 디렉터리를 읽을 수 없는 상태. NAS 연결과 권한 확인. 복구되면 `has recovered`가 나옵니다 |
| `NoSuchMethodError` 등 | 서버 이미지에 같은 라이브러리의 다른 버전이 있는지 |
| 시작 직후부터 모든 요청이 오류 | 감시 디렉터리가 있는지, 읽을 수 있는지. 고친 뒤 컨테이너를 재시작 |
