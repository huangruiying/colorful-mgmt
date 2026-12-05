# 基础镜像仓库地址；国内服务器访问 Docker Hub 很慢，默认走毫秒镜像，不可用时用 --build-arg BASE_REGISTRY=docker.io 切回官方
ARG BASE_REGISTRY=docker.1ms.run
# 在镜像内构建，不依赖宿主机 Maven 或 Java。
FROM ${BASE_REGISTRY}/library/maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml ./
COPY deploy/maven-settings.xml ./
# 工程是聚合工程：根目录 src 只剩建表脚本，代码在下面十个子工程目录里
COPY src ./src
COPY colorful-common ./colorful-common
COPY colorful-llm ./colorful-llm
COPY colorful-prompt ./colorful-prompt
COPY colorful-browser ./colorful-browser
COPY colorful-platform ./colorful-platform
COPY colorful-project ./colorful-project
COPY colorful-content ./colorful-content
COPY colorful-diagnosis ./colorful-diagnosis
COPY colorful-mcp ./colorful-mcp
COPY colorful-boot ./colorful-boot
# 依赖仓库挂载为构建缓存，跨次重建复用；只改代码不加依赖时不再重新下载
# 可执行包由 colorful-boot 在 package 阶段自动打出；命令行不再加 spring-boot:repackage，它会把其余子工程也打成可执行包，导致后面的子工程编译失败
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp -s maven-settings.xml -DskipTests package \
        dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=/build/dependencies

FROM ${BASE_REGISTRY}/library/eclipse-temurin:17-jdk-noble
ENV TZ=Asia/Shanghai PLAYWRIGHT_BROWSERS_PATH=/ms-playwright
WORKDIR /app
# 使用项目实际依赖安装对应浏览器，避免 Playwright 版本不匹配。
COPY --from=build /build/dependencies /tmp/playwright-dependencies
RUN java -cp '/tmp/playwright-dependencies/*' com.microsoft.playwright.CLI install --with-deps chromium \
    && apt-get update \
    && apt-get install -y --no-install-recommends xvfb xauth fonts-noto-cjk curl \
    && rm -rf /tmp/playwright-dependencies /var/lib/apt/lists/* \
    && useradd --create-home --uid 10001 geo \
    && chmod -R a+rX /ms-playwright
# 浏览器已在上一步安装；运行时跳过 Playwright.create() 自带的安装检查，geo 用户无权写浏览器目录。
ENV PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1
COPY --from=build --chown=geo:geo /build/colorful-boot/target/colorful-mgmt-1.0.0-SNAPSHOT.jar /app/app.jar
USER geo
EXPOSE 8010
# 虚拟显示兼容现有浏览器启动方式；由 Compose init 回收子进程。
ENTRYPOINT ["xvfb-run", "-a", "-s", "-screen 0 1920x1080x24", "java", "-jar", "/app/app.jar"]
