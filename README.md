# BlueMap-TownyControlMap

Аддон-плагин для **BlueMap** (Paper/Spigot/Folia 1.21+), отображающий территории **Towny**, нации, границы, маркеры войн (SiegeWar / TownyResources и др.) и мультиязычные popup-карточки на веб-карте.

## Локальная разработка

Требования: **JDK 25** (целевой байткод — Java 21).

```bash
# Запуск тестов
./gradlew test

# Сборка плагина (fat JAR)
./gradlew shadowJar
```

Готовый JAR: `plugin/build/libs/BlueMap-TownyControlMap-<version>.jar`.

Подробная документация по архитектуре, конфигурации и Docker-окружению находится в каталоге [docs/](docs/).
