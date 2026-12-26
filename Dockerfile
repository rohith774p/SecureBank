# Build an actual Core Java application from source. No Maven/MySQL driver is needed for the public demo.
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY src/main/java ./src/main/java
COPY src/main/resources ./src/main/resources
RUN mkdir -p /out/classes && find src/main/java -type f -name '*.java' > /out/sources.txt \
    && javac --release 17 -encoding UTF-8 -d /out/classes @/out/sources.txt \
    && cp -R src/main/resources/. /out/classes/ \
    && jar --create --file /out/securebank-web.jar --main-class securebank.web.WebMain -C /out/classes .

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /out/securebank-web.jar /app/securebank-web.jar
USER 10001:10001
EXPOSE 10000
ENTRYPOINT ["java","-Xms32m","-Xmx256m","-XX:+ExitOnOutOfMemoryError","-jar","/app/securebank-web.jar","--cloud"]
