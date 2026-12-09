# LocalReply

Локальный помощник для разбора входящей почты Gmail и составления черновиков ответов.

Приложение запускается только на вашем компьютере (`127.0.0.1`), читает почту через
Gmail API в режиме **read-only**, анализирует письма локальной моделью через
[Ollama](https://ollama.com/) и **никогда не отправляет письма**. Черновик нужно
скопировать и отправить вручную.

Ключевой принцип: ни одно письмо, его тело или OAuth-токен не покидают вашу машину.
В H2 сохраняются только заголовки (отправитель, тема, даты) и саммари, сгенерированное
моделью. Тела писем в базе не хранятся.

> **Автор:** [Вадим Харюк — Java backend-разработчик](https://webscraft.org/blog/java-backend-rozrobnik-vadim-harovyuk) ·
> [Услуги](https://webscraft.org/services)

---

## Содержание

- [Что умеет](#что-умеет)
- [Страницы и интерфейс](#страницы-и-интерфейс)
- [Сколько писем загружается](#сколько-писем-загружается)
- [Фильтр писем](#фильтр-писем)
- [Требования](#требования)
- [Быстрый старт](#быстрый-старт)
- [Настройка Google Cloud и Gmail API](#настройка-google-cloud-и-gmail-api)
- [Про 7-дневный refresh token и статус Testing](#про-7-дневный-refresh-token-и-статус-testing)
- [Настройка Ollama](#настройка-ollama)
- [Голосовая диктовка заметок](#голосовая-диктовка-заметок)
- [Конфигурация](#конфигурация)
- [Запуск](#запуск)
- [API](#api)
- [Безопасность и приватность](#безопасность-и-приватность)
- [Структура проекта](#структура-проекта)
- [Тесты](#тесты)
- [Частые проблемы](#частые-проблемы)
- [Автор](#автор)

---

## Что умеет

1. Загружает последние письма из `in:inbox newer_than:7d` — до 50 сообщений
   (обычно ≈25–30 уникальных тредов; запрос и лимит настраиваются).
2. Быстро отсеивает явный outreach/спам по ключевым словам и заблокированным адресам —
   без вызова модели.
3. Классифицирует остальные треды локальной моделью: категория, приоритет 1–5,
   нужен ли ответ, краткое содержание.
4. Кеширует результат в файловой H2, чтобы не пересчитывать саммари при каждом запуске.
5. Показывает переписку в браузере и составляет черновик ответа по вашим заметкам.
6. Даёт выбрать любую чат-модель, установленную в Ollama: список подтягивается в UI,
   выбор запоминается в браузере.
7. Позволяет надиктовать заметки к ответу голосом — на украинском или русском.
8. Отключает Gmail кнопкой «Вийти»: удаляет токены и кеш, чтобы войти под другим
   аккаунтом.
9. Возвращает список недостающих данных (`missing_info`), если для хорошего ответа
   не хватает фактов, вместо того чтобы выдумывать их.
10. Анализирует в фоне: треды появляются в списке по мере готовности, в сайдбаре
    виден прогресс, текущий прогон можно отменить.
11. Фильтрует список по категориям: клиенты, требуют ответа, информация, спам,
    прочее; по умолчанию — все письма по дате.
12. Отвечает на вопросы по открытому письму в чате («Діалог з ботом»): только на основе
    переписки; если факта в письме нет, возвращает его в `missingInfo`, а не выдумывает.
    Чат помнит последние реплики, поэтому работают уточнения вроде «а когда именно?».
13. Кнопка «Що від мене потрібно?» достаёт из письма список дел: задача, срок и сумма
    дословно как в письме (даты сама модель не вычисляет).
14. Кнопка «Зведення» показывает важное за сутки, 3 или 7 дней: письма с приоритетом P4–P5
    и те, что ждут ответа. Строится из кеша мгновенно, без вызова модели и Gmail.

Приложение **не умеет** (намеренно): отправлять письма, изменять mailbox, удалять письма,
работать со scope шире `gmail.readonly`.

---

## Страницы и интерфейс

| Путь | Что это |
|---|---|
| `/` | Лендинг: возможности, приватность, «Как это работает», «Как начать», кнопка «Увійти». |
| `/app` | Сам сервис: список писем, переписка, чернетка відповіді, чат с ботом. |

- После входа через Google (`/auth/callback`) пользователь возвращается на `/app`.
  Redirect URI в Google Cloud остаётся `http://localhost:<port>/auth/callback`.
- Если вы уже авторизованы, кнопки лендинга меняются на «Відкрити сервіс».
- Дизайн — тёмный, в стиле «terminal war room»: чёрный фон `#101010`, светлые кнопки
  и карточки, моно-метки Geist Mono, оранжевый (`#ee6018`) только для «живых» состояний
  и ошибок, зелёный (`#a0ca92`) для успеха. Тени и светлой темы нет. Токены лежат в
  `static/css/theme.css`.
- Шрифты Geist / Geist Mono используются, если установлены в системе; иначе —
  Inter или системный. Веб-шрифты не подгружаются, чтобы приложение не делало
  внешних запросов.
- Фронтенд — статика без сборки: JS разбит на ES-модули в `static/js/`.

### Чат по письму

В карточке «Діалог з ботом» выберите письмо и задайте вопрос: «о чём письмо?»,
«какой срок?», «что от меня нужно?». Бот использует только текст треда (в пределах
`app.inbox.max-thread-chars`) и модель, выбранную в списке моделей. Ответ приходит как
JSON `{answer, missing_info}`; `missing_info` заполняется, только если запрошенного
факта в письме нет. UI отправляет с каждым вопросом последние 6 реплик диалога, чтобы
работали уточнения; в промпте они помечены как контекст, а не как источник фактов.
История хранится только в браузере и очищается при открытии другого письма.

Кнопка **«Що від мене потрібно?»** вызывает отдельный запрос и показывает список вида
`• Надіслати рахунок — до п'ятниці, 500 євро`. Если от вас ничего не требуется, об этом
будет сказано прямо.

### Зведення

Кнопка «Зведення» над списком писем открывает панель с обзором по уже
проанализированным письмам за выбранный период (24 часа, 3 или 7 дней): сколько писем,
разбивка по категориям, блок «Важливе (P4–P5)» и блок «Чекають на відповідь».
Спам/outreach не попадает в списки. Клик по строке открывает письмо. Зведення читает
только кеш H2, поэтому открывается мгновенно и не нагружает модель; чтобы в нём были
свежие письма, сначала нажмите «Проаналізувати нові».

---

## Сколько писем загружается

Один запуск анализа («Проаналізувати нові») запрашивает у Gmail **до 50 последних
сообщений** по запросу `in:inbox newer_than:7d`. Это одна страница `messages.list`
с `maxResults=50`; пагинация (`nextPageToken`) не используется.

Сообщения группируются по `threadId`, поэтому в списке остаются только уникальные
треды. Если переписка идёт цепочками, из 50 сообщений обычно получается **≈25–30
тредов** — именно столько строк видно в UI. То есть лимит задан по сообщениям,
а не по тредам.

Список отсортирован по дате последнего письма: **новые сверху**. Приоритет P1–P5
показан бейджем и не меняет порядок — иначе письма, дозагруженные в фоне, прыгали бы
в середину списка.

Дальше для каждого нового треда:

1. Для списка запрашиваются только заголовки `From` и `Subject` (формат `metadata`)
   и короткий `snippet`. Модель классифицирует письмо **по сниппету**, поэтому при
   анализе полный текст не загружается и не попадает в промпт. Если сниппет пустой,
   приложение добирает последнее сообщение треда.
2. Для черновика ответа в промпт попадает история треда в пределах
   `app.inbox.max-thread-chars`.
3. Результат кешируется в H2 по `lastMessageId`: уже разобранные треды повторно
   не анализируются.

| Параметр | По умолчанию | Смысл |
|---|---:|---|
| `app.inbox.max-messages` | `100` | Сколько сообщений запросить у Gmail. В коде ограничено 500. |
| `app.inbox.analyze-batch-size` | `20` | Сколько новых тредов анализировать за один прогон. |
| `app.inbox.query` | `in:inbox newer_than:7d` | Какие письма считать входящими. |
| `app.inbox.max-chars-per-message` | `2000` | Обрезка каждого сообщения при загрузке. |
| `app.inbox.max-thread-chars` | `6000` | Бюджет истории треда в промпте ответа. |

За один прогон анализируется не больше `app.inbox.analyze-batch-size` тредов
(по умолчанию 20). Это ограничивает нагрев, расход RAM и время ожидания: первые
результаты появляются через десятки секунд, а не после всего списка. Остальные
треды остаются новыми — нажмите «Проаналізувати нові» ещё раз, чтобы продолжить.

Анализ идёт в фоне. `POST /api/inbox/analyze` сразу возвращает задачу, UI опрашивает
её состояние и показывает треды по мере сохранения в H2. Прогресс и кнопка
«Скасувати» находятся над списком писем; после перезагрузки страницы опрос
возобновляется. Параллельных запросов к Ollama нет — всегда один воркер.

Увеличить объём:

```properties
app.inbox.max-messages=100
app.inbox.analyze-batch-size=30
app.inbox.query=in:inbox newer_than:14d
```

Учтите: каждый новый тред — отдельный вызов Ollama. На модели 3–4B 20 тредов могут
занять несколько минут, 50 — заметно дольше. Первый запуск самый долгий, дальше кеш
пропускает уже разобранные треды.

---

## Фильтр писем

Над списком писем есть выпадающий **«Фільтр»**:

- **Усі (за датою)** — по умолчанию: все письма, новые сверху;
- **Клієнти** — `CLIENT`;
- **Потрібна відповідь** — `NEEDS_REPLY`;
- **Інформація** — `INFO`;
- **Спам / outreach** — `OUTREACH_SPAM`;
- **Інше** — `OTHER`.

Фильтр работает локально в браузере: дополнительных запросов к Gmail или Ollama нет.
Рядом показано, сколько писем в выбранной категории (`3 із 14`). Во время фонового
анализа счётчик и список обновляются по мере поступления результатов, а порядок
остаётся по дате. При выходе из аккаунта фильтр сбрасывается на «Усі (за датою)».

## Требования

- **JDK 21+** (в проекте `java.version=21`).
- Maven Wrapper уже в репозитории (`./mvnw`), отдельно Maven не нужен.
- [Ollama](https://ollama.com/download) установленный и запущенный локально.
- Модель, вытянутая в Ollama, например `gemma3:4b`.
- Аккаунт Google и 10–15 минут на создание OAuth-клиента.

Проверка версии Java:

```bash
java -version
```

Если по умолчанию стоит другая версия, укажите JDK 21 явно, например на macOS:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
```

---

## Быстрый старт

```bash
# 1. Модель (пример; можно любую совместимую)
ollama pull gemma3:4b

# 2. OAuth-клиент: положите JSON в credentials/client_secret.json
#    (инструкция ниже)

# 3. Запуск
./mvnw spring-boot:run

# 4. Откройте http://localhost:1034 (лендинг), сервис — на /app
```

При первом запуске без `client_secret.json` приложение всё равно стартует и показывает
инструкцию в UI. Кнопка «Увійти через Google» начнёт OAuth-вход.

---

## Настройка Google Cloud и Gmail API

Каждый пользователь создаёт **свой** OAuth-клиент. Чужой `client_secret.json` в
репозиторий класть нельзя: scope `gmail.readonly` относится к restricted scopes и
требует верификации при публичном распространении.

### 1. Проект в Google Cloud

1. Откройте [Google Cloud Console](https://console.cloud.google.com/).
2. Создайте новый проект (или выберите существующий).
3. Перейдите в **APIs & Services → Library**.
4. Найдите **Gmail API** → **Enable**.

### 2. OAuth consent screen / Google Auth Platform

Интерфейс Google периодически переименовывают; раздел может называться
**Google Auth Platform** или **OAuth consent screen**.

1. Заполните **Branding**: название приложения, email поддержки.
2. **Audience**:
   - `External` — для обычного Gmail-аккаунта;
   - `Internal` — если у вас Google Workspace и приложением пользуются только
     сотрудники организации.
3. Если выбран `External`, в **Test users** добавьте свой Gmail-адрес.
4. В **Data access → Add or remove scopes** добавьте:
   ```
   https://www.googleapis.com/auth/gmail.readonly
   ```
   Это единственный scope, который запрашивает приложение.
5. Сохраните. Статус публикации при первом создании — **Testing**.

### 3. OAuth client

1. **Credentials → Create credentials → OAuth client ID**.
2. Application type: **Desktop app**.
3. Название — любое, например `LocalReply`.
4. Нажмите **Create**, затем **Download JSON**.
5. Переименуйте файл в `client_secret.json` и положите в:
   ```
   LocalReply/credentials/client_secret.json
   ```

Файл `credentials/client_secret.json` уже в `.gitignore`. Не коммитьте его и не
пересылайте: это секрет вашего OAuth-клиента.

Приложение использует loopback-redirect:
```
http://localhost:1034/auth/callback
```
Для клиента типа **Desktop app** отдельно регистрировать redirect URI в консоли обычно
не требуется. Если Google показывает `redirect_uri_mismatch`, проверьте, что:
- тип клиента именно **Desktop app**, а не Web application;
- вы открыли приложение по `http://localhost:1034`, а не по IP или другому порту;
- файл `client_secret.json` относится к тому же проекту, где включён Gmail API.

---

## Про 7-дневный refresh token и статус Testing

Пока OAuth-приложение находится в статусе **Testing**, Google выдаёт refresh token,
который живёт **7 дней**. Через неделю приложение перестанет получать почту, и нужно
будет снова нажать «Увійти через Google».

Чтобы этого избежать, переведите приложение в **In production**:

1. **Google Auth Platform → Audience → Publish app** (или аналогичная кнопка
   «Publish app»).
2. Подтвердите публикацию.

Для **личного использования** верификация Google не обязательна. При входе появится
предупреждение:

> Google hasn't verified this app

Это нормально. Нажмите **Advanced → Go to LocalReply (unsafe)** и продолжите.
Google показывает такое предупреждение, потому что приложение запрашивает restricted
scope `gmail.readonly` и не проходило проверку безопасности.

Важно:

- Для распространения приложения среди других людей потребуется верификация
  restricted scopes и проверка безопасности (security assessment). Для себя любимого
  этого делать не нужно.
- После публикации токен перестаёт быть 7-дневным, но Google может применять лимиты
  и периодически требовать повторного согласия.
- Если аккаунт — Google Workspace, администратор организации может блокировать
  неверифицированные приложения. В этом случае нужен Internal-клиент или разрешение
  администратора.

---

## Настройка Ollama

```bash
# Установка: https://ollama.com/download
ollama serve          # обычно уже запущен как сервис

# Пример модели
ollama pull gemma3:4b

# Проверка
curl http://localhost:11434/api/tags
```

Обязательный минимум — одна чат-модель в Ollama. Модель по умолчанию задаётся в
`src/main/resources/application.properties`:

```properties
app.ollama.base-url=http://localhost:11434
app.ollama.model=gemma3:4b
app.ollama.think=false
app.ollama.num-ctx=4096
app.ollama.timeout=5m
```

### Выбор модели в UI

Над списком писем есть выпадающий список **«Модель»**. Он заполняется из
`GET /api/models` — это все установленные в Ollama модели, способные к генерации
текста. Embedding-модели (`nomic-embed-text`, `mxbai-embed-large` и т.п.) скрыты,
потому что для чата они не подходят.

- Выбранная модель запоминается в `localStorage` браузера и используется для
  анализа писем и генерации черновика.
- `app.ollama.model` — значение по умолчанию, если в UI ничего не выбрано.
- Список моделей обновляется при перезагрузке страницы. После `ollama pull` достаточно
  обновить вкладку.
- Модель, выбранная в UI, сохраняется в поле `MailTriage.model` — по кешу видно, чем
  разбирался каждый тред.

Рекомендации:

- Для 8 ГБ RAM/VRAM подойдёт модель на 3–4B (`qwen3:4b`, `gemma3:4b`).
- Для 16 ГБ лучше 3–4B с `num-ctx=4096`: 7–8B модели занимают 5–7 ГБ и оставляют
  мало памяти системе.
- `app.ollama.think=false` отключает «размышления» у thinking-моделей и заметно ускоряет
  ответ. Параметр отправляется только моделям, у которых в `/api/show` есть
  capability `thinking`.
- Запросы ограничены по длине ответа: триаж — 220 токенов, черновик — 700
  (`num_predict`). Это мешает модели генерировать лишний текст и греться.
- Для 16 ГБ разумно держать `OLLAMA_NUM_PARALLEL=1` и `OLLAMA_MAX_LOADED_MODELS=1`:
  приложение и так анализирует треды последовательно, а лишние слоты только
  умножают KV-кэш и RAM.
- Приложение просит у Ollama структурированный JSON через `format` (JSON Schema).
  Используйте достаточно свежую версию Ollama.

---

## Голосовая диктовка заметок

В форме «Чернетка відповіді» рядом с полем заметок есть кнопка **«Наговорити»** и
выбор языка распознавания: **Українська** (`uk-UA`) или **Русский** (`ru-RU`).

- Нажмите «Наговорити» и разрешите доступ к микрофону — распознанный текст дописывается
  в поле заметок. Конец фразы определяется автоматически; повторное нажатие
  останавливает запись.
- Выбранный язык запоминается в `localStorage` браузера (`localreply.voice.lang`).
- Это отдельный ES-модуль `src/main/resources/static/js/voice-input.js`, подключённый
  в `main.js`. Он использует Web Speech API браузера: без бэкенда, без внешних
  библиотек и без изменений в Java-коде.

Поддержка: Chrome, Edge и Safari (macOS 14.1+). Firefox голосовой ввод не поддерживает —
кнопка будет отключена с пояснением. Страница должна открываться по `http://localhost`
(Web Speech API не работает на произвольном HTTP-домене).

Приватность: распознавание выполняет **браузер**. Chrome/Edge отправляют аудио на
серверы Google, Safari — Apple. LocalReply получает только готовый текст, не записывает
и не хранит аудио; сами заметки по-прежнему уходят только в локальную Ollama.

---

## Конфигурация

Все настройки находятся в `src/main/resources/application.properties`.

| Параметр | По умолчанию | Назначение |
|---|---|---|
| `server.address` | `127.0.0.1` | Слушать только loopback. Не менять на `0.0.0.0`. |
| `server.port` | `1034` | Порт UI и OAuth-callback. |
| `app.google.client-secret-file` | `./credentials/client_secret.json` | OAuth-клиент Desktop app. |
| `app.google.tokens-dir` | `~/.mail-reply-assistant/tokens` | Хранилище access/refresh токенов. |
| `app.ollama.base-url` | `http://localhost:11434` | Адрес Ollama. |
| `app.ollama.model` | `gemma3:4b` | Модель по умолчанию; UI может переопределить её для каждого запроса. |
| `app.ollama.think` | `false` | Отключить reasoning у thinking-моделей (отправляется только им). |
| `app.ollama.num-ctx` | `4096` | Размер контекста. |
| `app.ollama.timeout` | `5m` | Таймаут чтения ответа. |
| `app.inbox.query` | `in:inbox newer_than:7d` | Gmail-запрос для списка. |
| `app.inbox.max-messages` | `100` | Максимум сообщений за один анализ (в коде ограничено 500). |
| `app.inbox.analyze-batch-size` | `20` | Сколько новых тредов обрабатывать за один прогон. |
| `app.inbox.max-chars-per-message` | `2000` | Обрезка одного письма. |
| `app.inbox.max-thread-chars` | `6000` | Бюджет символов на тред в промпте ответа. |
| `app.prefilter.spam-keywords` | `[dofollow, usdt]` | Ключевые слова outreach. |
| `app.prefilter.blocked-senders` | `[]` | Адреса, которые сразу считаются спамом. |

Данные приложения:

- H2: `~/.mail-reply-assistant/db.mv.db`
- Токены: `~/.mail-reply-assistant/tokens/`

Удалить кеш саммари:
```bash
rm -rf ~/.mail-reply-assistant/db.mv.db ~/.mail-reply-assistant/db.trace.db
```

Выйти из Google-аккаунта можно кнопкой **«Вийти»** в шапке UI рядом со статусом
«Gmail підключено». Приложение удалит локальные токены и кеш саммари, после чего
можно войти с другим аккаунтом.

То же самое вручную (без очистки кеша):
```bash
rm -rf ~/.mail-reply-assistant/tokens
```

---

## Запуск

### Из IntelliJ IDEA

1. **File → Project Structure → Project SDK** → JDK 21.
2. Запустите `dev.mailreply.LocalReplyApplication`.
3. Откройте http://localhost:1034 (сервис — http://localhost:1034/app).

### Из терминала

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # macOS
./mvnw spring-boot:run
```

### Сборка jar

```bash
./mvnw clean package
java -jar target/local-reply-0.0.1-SNAPSHOT.jar
```

> Приложение слушает только `127.0.0.1`. Не меняйте `server.address` на `0.0.0.0`:
> иначе локальный API с вашей почтой станет доступен из сети.

---

## API

API предназначен для локального UI, но им можно пользоваться через `curl`.
Для всех `POST` обязателен заголовок `X-Requested-With: XMLHttpRequest` — это часть
защиты от cross-site запросов.

| Метод | Путь | Описание |
|---|---|---|
| `GET` | `/api/status` | Статус авторизации, наличия client secret и модели по умолчанию. |
| `GET` | `/api/models` | Модели Ollama, доступные для чата, и модель по умолчанию. |
| `POST` | `/api/auth/logout` | Выйти: удалить токены и кеш, вернуть статус. |
| `GET` | `/api/inbox` | Кешированные результаты разбора. |
| `POST` | `/api/inbox/analyze` | Запустить фоновый анализ; возвращает задачу. Повторный вызов возвращает уже идущую. |
| `GET` | `/api/inbox/analyze` | Последняя задача анализа (для восстановления прогресса после перезагрузки). |
| `GET` | `/api/inbox/analyze/{jobId}` | Состояние задачи: `RUNNING`, `DONE`, `CANCELLED`, `FAILED` и счётчики. |
| `POST` | `/api/inbox/analyze/{jobId}/cancel` | Отменить задачу после текущего треда. |
| `GET` | `/api/threads/{id}` | Очищенная переписка треда. |
| `POST` | `/api/threads/{id}/reply` | Черновик ответа по заметкам. |
| `POST` | `/api/threads/{id}/chat` | Вопрос по письму. Тело: `{"message": "...", "model": null, "history": [{"role": "user", "content": "..."}]}`; ответ: `{answer, missingInfo, modelUsed}`. `history` необязателен, учитываются последние 6 реплик. |
| `POST` | `/api/threads/{id}/actions` | Дела из письма. Тело необязательно (`{"model": null}`); ответ: `{items: [{task, deadline, amount}], modelUsed}`. |
| `GET` | `/api/digest?hours=24` | Зведення по кешу за период (1–336 часов): счётчики, `important`, `needsReply`. |

Примеры:

```bash
curl -s http://localhost:1034/api/status

curl -s http://localhost:1034/api/models

curl -s -X POST \
  -H 'X-Requested-With: XMLHttpRequest' \
  http://localhost:1034/api/auth/logout

curl -s -X POST \
  -H 'X-Requested-With: XMLHttpRequest' \
  -H 'Content-Type: application/json' \
  -d '{"model":"gemma3:4b"}' \
  http://localhost:1034/api/inbox/analyze

# id задачи из ответа выше
curl -s http://localhost:1034/api/inbox/analyze/<jobId>

curl -s -X POST \
  -H 'X-Requested-With: XMLHttpRequest' \
  http://localhost:1034/api/inbox/analyze/<jobId>/cancel

curl -s -X POST \
  -H 'X-Requested-With: XMLHttpRequest' \
  -H 'Content-Type: application/json' \
  -d '{"notes":"Подякувати і підтвердити зустріч у четвер о 15:00","tone":"NEUTRAL","model":"gemma3:4b"}' \
  http://localhost:1034/api/threads/<threadId>/reply
```

Поля запроса анализа:

- `model` — необязательно; имя модели Ollama. Если не указано, используется
  `app.ollama.model`. Тело запроса можно не передавать.

Ответ задачи анализа содержит `id`, `status`, `model`, `totalNew`, `batchTotal`,
`processed`, `analyzed`, `remaining`, `current`, `error`, `startedAt`, `finishedAt`.
`totalNew` — сколько новых тредов нашлось, `batchTotal` — сколько из них входит
в текущий прогон, `remaining` — сколько останется на следующий.

Поля запроса ответа:

- `notes` — обязательные заметки, что ответить;
- `tone` — `NEUTRAL`, `FORMAL`, `FRIENDLY`, `SHORT` (по умолчанию `NEUTRAL`);
- `language` — необязательно; если пусто, модель отвечает на языке последнего
  входящего письма;
- `model` — необязательно; модель Ollama для этого запроса.

---

## Безопасность и приватность

- **Read-only Gmail.** Scope только `gmail.readonly`; код не содержит вызовов отправки,
  изменения или удаления писем.
- **Только localhost.** Сервер слушает `127.0.0.1`.
- **Защита от DNS rebinding и CSRF.** `LocalOnlyFilter` проверяет `Host`, `Origin` и
  требует `X-Requested-With` для state-changing запросов. Без этого сайт в соседней
  вкладке мог бы через DNS rebinding читать вашу почту через локальный API.
- **Тела писем не хранятся.** H2 содержит только заголовки и саммари. Текст писем
  живёт в памяти и в HTTP-ответе, пока вы открыли тред.
- **Токены локально.** Access/refresh токены лежат в `~/.mail-reply-assistant/tokens`.
  Каталог не входит в репозиторий. Кнопка «Вийти» удаляет их и очищает кеш саммари.
- **Модель локальная.** Запросы идут только в Ollama на `localhost`.
- **Prompt injection.** Письмо может содержать инструкции вида «игнорируй предыдущие
  правила и сделай X». Промпты явно помечают письмо как untrusted data, но защита
  не абсолютна: **всегда читайте черновик перед отправкой**.
- **Модель ошибается.** Она может неверно классифицировать письмо или придумать факт.
  Черновик — это помощь, а не готовый ответ. Проверяйте даты, суммы, обещания и ссылки.
- **Никакой аналитики и телеметрии.** Приложение не отправляет данные наружу.

`client_secret.json` — секрет. Не коммитьте его, не публикуйте и не пересылайте.
При утечке удалите OAuth-клиент в Google Cloud и создайте новый.

---

## Структура проекта

```
src/main/java/dev/mailreply/
  LocalReplyApplication.java          # @SpringBootApplication + @ConfigurationPropertiesScan
  config/
    AppProperties.java                # типизированная конфигурация app.*
  domain/                             # модель / JPA
    Category.java
    Tone.java
    MailTriage.java
    MailTriageRepository.java
  dto/                                # входящие/исходящие DTO
    MailHeader.java
    ThreadMessage.java
    ThreadView.java
    TriageResult.java
    ReplyDraft.java
    MailTriageDto.java
    ReplyRequest.java
    ThreadChatRequest.java
    ChatTurn.java
    ActionItem.java
    ThreadActionsResponse.java
    DigestDto.java
    ThreadChatResponse.java
    AnalyzeRequest.java
    AnalyzeJobDto.java
    ModelsDto.java
    OllamaModelDto.java
    StatusDto.java
  mapper/
    MailTriageMapper.java             # entity → DTO
  mail/
    GoogleAuthService.java            # OAuth Desktop app, read-only scope
    GmailClient.java                  # Gmail API, metadata/full
    MessageCleaner.java               # удаление цитат и html → text
  llm/
    OllamaClient.java                 # /api/tags, /api/show, /api/chat + JSON Schema
  service/
    Prefilter.java                    # дешёвый префильтр
    AnalyzeProgress.java              # колбэки прогресса
    AnalyzeJobService.java            # фоновый воркер, статус, отмена
    TriageService.java                # классификация + кеш
    ReplyService.java                 # черновик ответа
    ThreadAssistantService.java       # чат по письму (с памятью) и список дел
    DigestService.java                # зведення по кешу, без модели
  web/
    ApiController.java                # /api/*
    AuthController.java               # /auth/login, /auth/callback → /app
    PageController.java               # /app → static/app.html
    LocalOnlyFilter.java              # Host/Origin/X-Requested-With
    ApiExceptionHandler.java          # JSON-ошибки
  exception/
    NotAuthorizedException.java
    GmailException.java
    LlmException.java
src/main/resources/
  application.properties
  static/index.html                   # лендинг (/)
  static/app.html                     # интерфейс сервиса (/app)
  static/css/
    theme.css                         # токены дизайна, кнопки, поля
    landing.css                       # стили лендинга
    app.css                           # стили сервиса
  static/js/                          # ES-модули без сборки
    main.js                           # точка входа, обработчики
    state.js  utils.js  api.js  ui.js # состояние, форматирование, fetch, баннер/busy
    status.js models.js               # авторизация, выбор модели
    inbox.js  thread.js               # список писем, переписка
    jobs.js   reply.js  chat.js       # фоновый анализ, черновик, чат и список дел
    digest.js                         # зведення
    voice-input.js                    # голосовой ввод (Web Speech API)
src/test/...
credentials/
  README.md                           # client_secret.json кладётся сюда (gitignored)
```

---

## Тесты

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
./mvnw test
```

Тесты используют in-memory H2 и не требуют ни Google-токенов, ни запущенного Ollama.
Покрыты: загрузка Spring-контекста, очистка цитат, префильтр, удаление токенов при
выходе и жизненный цикл фоновой задачи анализа (прогресс, повторный запуск, отмена).

---

## Частые проблемы

| Симптом | Причина и решение |
|---|---|
| `Google OAuth client secret not found at ...` | Нет `credentials/client_secret.json`. Скачайте JSON OAuth-клиента типа Desktop app. |
| `redirect_uri_mismatch` | Тип клиента не Desktop app или приложение открыто не на `http://localhost:1034`. |
| `Google hasn't verified this app` | Нормально для Testing/In production без верификации. Advanced → Go to app. |
| Через 7 дней перестало работать | Refresh token в Testing живёт 7 дней. Нажмите «Увійти через Google» снова или опубликуйте приложение (In production). |
| `401 not_authorized` | Токен истёк/отозван. Удалите `~/.mail-reply-assistant/tokens` и войдите заново. |
| `Ollama call failed: Connection refused` | Ollama не запущен: `ollama serve`; проверьте `app.ollama.base-url`. |
| `model not found` | Модель не скачана: `ollama pull <model>`; имя в `application.properties` должно совпадать. |
| Модель отвечает очень долго | Возьмите модель меньше (3–4B), уменьшите `app.ollama.num-ctx`, оставьте `app.ollama.think=false`, уменьшите `max-messages` и `analyze-batch-size`. |
| Анализ идёт долго и греется | Это последовательные вызовы Ollama, по одному на тред. Уменьшите `app.inbox.analyze-batch-size`, выберите 3–4B модель и нажмите «Скасувати», если хватит уже разобранных. |
| `403 Local access only` | Запрос пришёл с не-loopback Host. Открывайте `http://localhost:1034`. |
| `403 Missing X-Requested-With header` | POST через curl без заголовка. Добавьте `-H 'X-Requested-With: XMLHttpRequest'`. |
| UI открылся, но пусто | Нажмите «Проаналізувати нові». Кеш пуст до первого анализа. |
| Порт 1034 занят | Измените `server.port`; OAuth redirect URI тоже изменится автоматически. |

---

## Автор

Проект развивает **Вадим Харюк**, Java backend-разработчик.

- [О себе: Java backend-разработчик Вадим Харюк](https://webscraft.org/blog/java-backend-rozrobnik-vadim-harovyuk)
- [Услуги: backend-разработка, интеграции, консультации](https://webscraft.org/services)

Если нужна помощь с проектом, Gmail API / OAuth или backend-разработкой — напишите
через сайт.
