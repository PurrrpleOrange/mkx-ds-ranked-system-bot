# Архитектура

## Общая схема

Приложение представляет собой один Spring Boot-процесс. HTTP API отсутствует: внешней точкой входа служат Discord interactions, получаемые через JDA.

```mermaid
flowchart LR
    Discord[Discord API] --> JDA[JDA]
    JDA --> L[Listeners]
    L --> S[Services]
    S --> R[Spring Data repositories]
    R --> JPA[JPA / Hibernate]
    JPA --> PG[(PostgreSQL)]

    L --> F[Formatter Layer]
    L --> E[DiscordErrorMessageMapper]
    S --> DTO[DTO]
    FM[Flyway migrations] --> PG
```

Основное направление зависимостей:

```text
Discord / JDA
    ↓
Listeners
    ↓
Services
    ↓
Spring Data repositories
    ↓
JPA / Hibernate
    ↓
PostgreSQL
```

## Discord-слой

Java-пакеты Discord-слоя:

- `discord.listeners.admin` — административное меню и обработчики сезонов, матчей и игроков.
- `discord.listeners.ranked` — меню игрока, профиль, статистика, внесение и подтверждение матчей.
- `discord.listeners.common` — общие функции чтения форм и отправки ответов.
- `discord.formatter.admin` — административные представления и публикация рейтинга.
- `discord.formatter.ranked` — пользовательские представления и сообщения о матчах.
- `discord.formatter.common` — общий форматтер таблиц.

Пакеты тестов повторяют структуру соответствующих production-пакетов.

JDA направляет события трём специализированным listener’ам:

```mermaid
flowchart TB
    JDA[JDA events] --> RL[RankedCommandListener]
    JDA --> CL[MatchConfirmationListener]
    JDA --> AL[AdminCommandListener]
```

### `DiscordConfig`

Это Spring configuration/bootstrap component, а не звено runtime request flow. Он создаёт singleton `JDA`, включает intents `GUILD_MESSAGES` и `DIRECT_MESSAGES`, регистрирует три listener’а и ожидает готовности подключения. После подключения глобально обновляет две slash-команды:

- `/ranked` без специальных default permissions;
- `/admin` с default permission `ADMINISTRATOR`.

При завершении Spring context вызывается `JDA.shutdown()`.

### `RankedCommandListener`

Обрабатывает `/ranked`, регистрацию и изменение профиля, кнопки пользовательского меню, выбор соперника, выбор игрока для истории, leaderboard и историю матчей. Пользовательские меню и списки отправляются ephemeral. Listener делегирует работу RankedProfileHandler, RankedStatisticsHandler и RankedMatchReportHandler; обработка исключений централизована.

### `RankedMatchReportHandler`

Получает события от RankedCommandListener, открывает выбор соперника и обрабатывает динамические формы `modal:report_match:{opponentDiscordId}`. Он парсит счёт, вызывает предварительную бизнес-валидацию и публикует сообщение с кнопками подтверждения и отклонения.

### `MatchConfirmationListener`

Обрабатывает публичные кнопки результата. Подтверждение разрешено только заявленному сопернику; отклонение — репортеру или сопернику. После успешного действия исходное сообщение редактируется, а компоненты удаляются.

### `AdminCommandListener`

Обрабатывает `/admin` и все `admin:*` interactions. Для slash-команды, каждой кнопки, modal и user-select повторно проверяются наличие guild/member и permission `ADMINISTRATOR`. Listener маршрутизирует события к AdminSeasonHandler, AdminMatchHandler и AdminPlayerHandler. Обработчики зависят от фасада `AdminService`, а не от репозиториев.

### Formatter layer

`RankedMessageFormatter` и `AdminMessageFormatter` строят embeds и текстовые представления; управление сезонами, матчами и игроками использует отдельные форматтеры. RankedMatchFormatter оформляет подтверждения результатов. `DiscordTableFormatter` выравнивает таблицы, очищает ячейки и разбивает длинный вывод по безопасному лимиту сообщения. В этом слое находятся JDA-типы `MessageEmbed`; сервисный слой их не использует.

### `LeaderboardPublisher`

Отдельный Spring-компонент планирует публикации после запуска и успешных транзакций, повторяет незавершённые публикации по расписанию, редактирует или восстанавливает сообщения рейтинга. Формат рейтинга строит `AdminMessageFormatter`; объявление об активации сезона — `AdminSeasonFormatter`. Сценарий активации из `AdminSeasonHandler` регистрирует канал для отложенного объявления через `AdminService`.

### `DiscordErrorMessageMapper`

Преобразует ожидаемые `BusinessException` в сообщения для пользователя и отделяет их от внутренних ошибок. Неожиданные исключения логируются listener’ом, а пользователю возвращается общее сообщение без технических деталей.

## Сервисный слой

Пакеты сервисов разделены по предметным областям:

- `service.match`: `MatchService` (подтверждение и откат), `MatchQueryService` (preview, история, сведения), `MatchValidator` и `EloCalculator`.
- `service.season`: `SeasonService` (lifecycle), `SeasonQueryService` (поиск сезона, включая чтение с блокировкой), `SeasonHistoryService`, `SeasonMapper`.
- `service.player`: профиль, участие и регистрация.
- `service.leaderboard`: чтение рейтинга и запросы на обновление публикации.
- `service.admin`: фасад над сервисами по предметным областям.

Границы транзакций записи остаются в сервисах изменения данных. Методы чтения используют read-only транзакции; получение shared/read-lock активного сезона выполняется в обычной транзакции и входит в ту же бизнес-операцию.

- `RegistrationService` создаёт или повторно использует постоянного игрока и регистрирует его в активном сезоне; также меняет сезонный display name.
- `PlayerService` формирует пользовательский и административный профиль, вычисляет текущее место и перечисляет всех участников активного сезона.
- `MatchService` записывает подтверждённый матч и выполняет арифметический rollback; `MatchQueryService` формирует preview, выдаёт историю и информацию о матчах. `MatchValidator` проверяет инварианты FT5 и rollback.
- `EloCalculator` — чистая статическая Java-функция без Spring-зависимостей.
- `LeaderboardService` строит текущую или финальную таблицу и присваивает tier по месту.
- `SeasonService` управляет lifecycle и сохраняет `finalRank` при завершении; `SeasonQueryService` отвечает за поиск и чтение сезонов.
- `SeasonHistoryService` читает только завершённые сезоны и их снимки.
- `AdminService` — тонкий фасад над сервисами для административного Discord-слоя.

Публичные методы сервисов принимают Discord ID, числа, строки и даты и возвращают immutable record DTO. JDA events, callbacks, embeds и компоненты в business/service layer отсутствуют.

## Репозитории, DTO и сущности

Spring Data repositories инкапсулируют запросы, сортировку и JPA lock modes. Сущности `PlayerEntity`, `SeasonEntity`, `SeasonPlayerEntity` и `MatchEntity` отображают четыре таблицы. DTO фиксируют данные, которые разрешено передавать за границу транзакции; это особенно важно при `spring.jpa.open-in-view=false`.

## Транзакции и конкурентный доступ

Транзакционные границы расположены на сервисных операциях:

- запросы профиля, leaderboard, истории и preview помечены `@Transactional(readOnly = true)`;
- регистрация, изменение имени, запись/rollback матча и lifecycle сезона выполняются в обычных `@Transactional`;
- mapping lazy-связей в DTO выполняется внутри сервисной транзакции.

Для согласования операций используются database locks:

1. Запись матча получает `PESSIMISTIC_READ` на строку активного сезона. Завершение или изменение сезона требует `PESSIMISTIC_WRITE`, поэтому не может пройти посередине записи матча.
2. Обе записи `season_players` блокируются `PESSIMISTIC_WRITE` одним запросом с `ORDER BY sp.id`. Стабильный порядок предотвращает lost update и снижает риск deadlock для матчей с общим участником.
3. Регистрация также держит read-lock активного сезона до создания участия, поэтому завершение сезона не может зафиксировать снимок и одновременно пропустить позднего участника.
4. Завершение сезона берёт write-lock сезона, вычисляет standings, записывает `finalRank` и переводит сезон в `FINISHED` в одной транзакции.
5. Rollback сначала блокирует матч на запись, затем активный сезон на чтение и обе записи участников на запись. Повторный rollback уже удалённого матча завершается `MatchNotFoundException`.
6. Создание уникального ника и активация сезона дополнительно защищены ограничениями PostgreSQL; `DataIntegrityViolationException` для ожидаемых конфликтов преобразуется в business error.
7. Исключение игрока и изменение его имени берут read-lock сезона и write-lock участия. Запись матча проверяет исключение после блокировки обоих участников. Поэтому параллельный матч либо завершается до исключения и сохраняется, либо отклоняется без изменения рейтинга. Завершение сезона не может пройти посередине исключения.

Интеграционные тесты проверяют гонки общих rating updates, match/finish, registration/finish, rollback/finish, повторную Discord identity и регистронезависимый display name.

## Elo

Начальный рейтинг — 1000. Expected score рассчитывается по стандартной шкале 400, а фактический результат учитывает разницу счёта FT5 как `0.5 + sqrt(diff) * 0.2`. K-factor зависит от числа уже сыгранных матчей: 16 до пятой игры, 24 для 5–9 игр и 32 начиная с десятой. Победитель всегда получает минимум `+1`, проигравший теряет минимум `-1`, но итоговый рейтинг ограничен снизу нулём. В `matches` сохраняется именно фактически применённая delta после этого ограничения.

## Ограничения interaction-flow

Подтверждающее сообщение не является отдельной сущностью БД: Discord IDs и счёт кодируются в component ID. `MatchConfirmationListener` хранит обработанные Discord message ID в локальном `ConcurrentHashMap` в течение часа.

Это даёт защиту от параллельных повторных нажатий в одном процессе. После успеха кнопки удаляются из сообщения; после business/internal error guard снимается и операцию можно повторить. Ограничение не является долговечной идемпотентностью: guard теряется при рестарте, не разделяется между несколькими экземплярами приложения и не запрещает создать несколько разных confirmation messages для одного результата. В схеме БД нет уникального ключа Discord interaction или challenge.

Административный rollback восстанавливает сохранённые delta и `gamesPlayed`, но не пересчитывает Elo более поздних матчей. Код разрешает удалить любой матч активного сезона, если обратное применение не делает рейтинг или число игр отрицательными.
