# 빌드는 호스트 아키텍처에서 한 번만 한다. 테스트는 DB가 필요하므로 CI에서 돌린다.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src/main src/main
RUN ./gradlew --no-daemon bootJar

FROM eclipse-temurin:21-jre
# 서울 리전 RDS 인증 기관을 신뢰 목록에 넣어 sslMode=VERIFY_IDENTITY로 접속한다.
ADD https://truststore.pki.rds.amazonaws.com/ap-northeast-2/ap-northeast-2-bundle.pem /tmp/rds.pem
RUN awk '/BEGIN CERTIFICATE/{close(f); f="/tmp/rds-" ++n ".crt"} f{print > f}' /tmp/rds.pem \
    && for cert in /tmp/rds-*.crt; do \
         keytool -importcert -noprompt -cacerts -storepass changeit -alias "$(basename "$cert" .crt)" -file "$cert" || exit 1; \
       done \
    && rm /tmp/rds*
WORKDIR /app
COPY --from=build /app/build/libs/*-SNAPSHOT.jar app.jar
# 생성 이미지 저장 폴더. 볼륨을 처음 붙일 때 이 소유자가 복사되므로 실행 사용자에게 준다.
RUN mkdir storage && chown 10001 storage
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "app.jar"]
