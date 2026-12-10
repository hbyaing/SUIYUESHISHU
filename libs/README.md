# 构建依赖

- [官方 GeckoLib Forge 4.4.9](https://modrinth.com/mod/geckolib/version/RBA7lJaW)。不需要私改版。
- [Curios Forge 5.11.0+1.20.1](https://modrinth.com/mod/curios/version/QBtodtmR)。
- `mclib-20.jar` 仅供编译；运行时由官方 GeckoLib 提供，不打入主模组。

Gradle 可下载上面两个官方前置，或复用本目录的同名 JAR。使用 Java 17、Gradle 8.8、Minecraft 1.20.1、Forge 47.3.22，主模组不捆绑前置。QA 须显式传入 `-Pqa`。
