FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN sh build.sh

FROM eclipse-temurin:21-jre
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg fontconfig fonts-liberation fonts-dejavu-core fonts-lyx \
 && rm -rf /var/lib/apt/lists/*
COPY --from=build /app/build/lpd2mp4.jar /app/lpd2mp4.jar
COPY LICENSE.md COPYING.GPL NOTICE.md /app/
ENTRYPOINT ["java", "-jar", "/app/lpd2mp4.jar"]
