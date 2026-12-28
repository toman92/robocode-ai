FROM eclipse-temurin:17-jdk

ENV _JAVA_OPTIONS="-Dsun.java2d.uiScale=2"

RUN apt-get update && apt-get install -y \
    libxext6 libxrender1 libxtst6 libxi6 \
    unzip wget xvfb ffmpeg \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /opt/robocode
RUN wget -q https://sourceforge.net/projects/robocode/files/robocode/1.9.5.2/robocode-1.9.5.2-setup.jar/download -O robocode-setup.jar \
    && unzip -q robocode-setup.jar \
    && rm robocode-setup.jar \
    && sed -i 's/\r$//' *.sh \
    && chmod +x *.sh

COPY entrypoint.sh /entrypoint.sh
RUN sed -i 's/\r$//' /entrypoint.sh && chmod +x /entrypoint.sh

# Inject default properties to disable inter-round delays
COPY robocode.properties /opt/robocode/config/robocode.properties

CMD ["/entrypoint.sh"]