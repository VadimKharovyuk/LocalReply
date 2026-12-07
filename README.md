# LocalReply

Локальный помощник для разбора входящей почты Gmail и составления черновиков ответов.

Приложение запускается только на вашем компьютере (`127.0.0.1`), читает почту через
Gmail API в режиме **read-only**, анализирует письма локальной моделью через
[Ollama](https://ollama.com/) и **никогда не отправляет письма**. Черновик нужно
скопировать и отправить вручную.

Ключевой принцип: ни одно письмо, его тело или OAuth-токен не покидают вашу машину.
В H2 сохраняются только заголовки (отправитель, тема, даты) и саммари, сгенерированное
моделью. Тела писем в базе не хранятся.

---

## Содержание

- [Что умеет](#что-умеет)
- [Требования](#требования)
- [Быстрый старт](#быстрый-старт)
- [Настройка Google Cloud и Gmail API](#настройка-google-cloud-и-gmail-api)
- [Про 7-дневный refresh token и статус Testing](#про-7-дневный-refresh-token-и-статус-testing)
- [Настройка Ollama](#настройка-ollama)
- [Конфигурация](#конфигурация)
- [Запуск](#запуск)
- [API](#api)
- [Безопасность и приватность](#безопасность-и-приватность)
- [Структура проекта](#структура-проекта)
- [Тесты](#тесты)
- [Частые проблемы](#частые-проблемы)

---

## Что умеет

1. Загружает последние письма из `in:inbox newer_than:7d` (запрос настраивается).
2. Быстро отсеивает явный outreach/спам по ключевым словам и заблокированным адресам —
   без вызова модели.
3. Классифицирует остальные треды локальной моделью: категория, приоритет 1–5,
   нужен ли ответ, краткое содержание.
4. Кеширует результат в файловой H2, чтобы не пересчитывать саммари при каждом запуске.
5. Показывает переписку в браузере и составляет черновик ответа по вашим заметкам.
6. Возвращает список недостающих данных (`missing_info`), если для хорошего ответа
   не хватает фактов, вместо того чтобы выдумывать их.

Приложение **не умеет** (намеренно): отправлять письма, изменять mailbox, удалять письма,
работать со scope шире `gmail.readonly`.

---

## Требования

- **JDK 21+** (в проекте `java.version=21`).
- Maven Wrapper уже в репозитории (`./mvnw`), отдельно Maven не нужен.
- [Ollama](https://ollama.com/download) установленный и запущенный локально.
- Модель, вытянутая в Ollama, например `qwen3:8b`.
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
ollama pull qwen3:8b

# 2. OAuth-клиент: положите JSON в credentials/client_secret.json
#    (инструкция ниже)

# 3. Запуск
./mvnw spring-boot:run

# 4. Откройте http://localhost:8080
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
http://localhost:8080/auth/callback
```
Для клиента типа **Desktop app** отдельно регистрировать redirect URI в консоли обычно
не требуется. Если Google показывает `redirect_uri_mismatch`, проверьте, что:
- тип клиента именно **Desktop app**, а не Web application;
- вы открыли приложение по `http://localhost:8080`, а не по IP или другому порту;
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
ollama pull qwen3:8b

# Проверка
curl http://localhost:11434/api/tags
```

Модель задаётся в `src/main/resources/application.properties`:

```properties
app.ollama.base-url=http://localhost:11434
app.ollama.model=qwen3:8b
app.ollama.think=false
app.ollama.num-ctx=8192
app.ollama.timeout=5m
```

Рекомендации:

- Для 8 ГБ RAM/VRAM подойдёт модель на 3–4B (`qwen3:4b`, `gemma3:4b`).
- Для 16 ГБ+ можно брать 7–8B (`qwen3:8b`, `llama3.1:8b`, `mistral-nemo`).
- `app.ollama.think=false` отключает «размышления» у thinking-моделей и заметно ускоряет
  ответ. Если модель не поддерживает параметр `think`, уберите эту строку из
  `application.properties` (тогда значение будет `null`).
- Приложение просит у Ollama структурированный JSON через `format` (JSON Schema).
  Используйте достаточно свежую версию Ollama.

---

## Конфигурация

Все настройки находятся в `src/main/resources/application.properties`.

| Параметр | По умолчанию | Назначение |
|---|---|---|
| `server.address` | `127.0.0.1` | Слушать только loopback. Не менять на `0.0.0.0`. |
| `server.port` | `8080` | Порт UI и OAuth-callback. |
| `app.google.client-secret-file` | `./credentials/client_secret.json` | OAuth-клиент Desktop app. |
| `app.google.tokens-dir` | `~/.mail-reply-assistant/tokens` | Хранилище access/refresh токенов. |
| `app.ollama.base-url` | `http://localhost:11434` | Адрес Ollama. |
| `app.ollama.model` | `qwen3:8b` | Имя модели. |
| `app.ollama.think` | `false` | Отключить reasoning у thinking-моделей. |
| `app.ollama.num-ctx` | `8192` | Размер контекста. |
| `app.ollama.timeout` | `5m` | Таймаут чтения ответа. |
| `app.inbox.query` | `in:inbox newer_than:7d` | Gmail-запрос для списка. |
| `app.inbox.max-messages` | `50` | Максимум писем за один анализ. |
| `app.inbox.max-chars-per-message` | `3000` | Обрезка одного письма. |
| `app.inbox.max-thread-chars` | `9000` | Бюджет символов на тред в промпте ответа. |
| `app.prefilter.spam-keywords` | `[dofollow, usdt]` | Ключевые слова outreach. |
| `app.prefilter.blocked-senders` | `[]` | Адреса, которые сразу считаются спамом. |

Данные приложения:

- H2: `~/.mail-reply-assistant/db.mv.db`
- Токены: `~/.mail-reply-assistant/tokens/`

Удалить кеш саммари:
```bash
rm -rf ~/.mail-reply-assistant/db.mv.db ~/.mail-reply-assistant/db.trace.db
```

Выйти из Google-аккаунта (удалить токены):
```bash
rm -rf ~/.mail-reply-assistant/tokens
```

---

## Запуск

### Из IntelliJ IDEA

1. **File → Project Structure → Project SDK** → JDK 21.
2. Запустите `dev.mailreply.LocalReplyApplication`.
3. Откройте http://localhost:8080.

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
| `GET` | `/api/status` | Статус авторизации, наличия client secret и модели. |
| `GET` | `/api/inbox` | Кешированные результаты разбора. |
| `POST` | `/api/inbox/analyze` | Разобрать новые треды. Может занять минуты. |
| `GET` | `/api/threads/{id}` | Очищенная переписка треда. |
| `POST` | `/api/threads/{id}/reply` | Черновик ответа по заметкам. |

Примеры:

```bash
curl -s http://localhost:8080/api/status

curl -s -X POST \
  -H 'X-Requested-With: XMLHttpRequest' \
  http://localhost:8080/api/inbox/analyze

curl -s -X POST \
  -H 'X-Requested-With: XMLHttpRequest' \
  -H 'Content-Type: application/json' \
  -d '{"notes":"Подякувати і підтвердити зустріч у четвер о 15:00","tone":"NEUTRAL"}' \
  http://localhost:8080/api/threads/<threadId>/reply
```

Поля запроса ответа:

- `notes` — обязательные заметки, что ответить;
- `tone` — `NEUTRAL`, `FORMAL`, `FRIENDLY`, `SHORT` (по умолчанию `NEUTRAL`);
- `language` — необязательно; если пусто, модель отвечает на языке последнего
  входящего письма.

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
  Каталог не входит в репозиторий.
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
    StatusDto.java
  mapper/
    MailTriageMapper.java             # entity → DTO
  mail/
    GoogleAuthService.java            # OAuth Desktop app, read-only scope
    GmailClient.java                  # Gmail API, metadata/full
    MessageCleaner.java               # удаление цитат и html → text
  llm/
    OllamaClient.java                 # /api/chat + JSON Schema
  service/
    Prefilter.java                    # дешёвый префильтр
    TriageService.java                # классификация + кеш
    ReplyService.java                 # черновик ответа
  web/
    ApiController.java                # /api/*
    AuthController.java               # /auth/login, /auth/callback
    LocalOnlyFilter.java              # Host/Origin/X-Requested-With
    ApiExceptionHandler.java          # JSON-ошибки
  exception/
    NotAuthorizedException.java
    GmailException.java
    LlmException.java
src/main/resources/
  application.properties
  static/index.html                   # минимальный UI без сборки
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
Покрыты: загрузка Spring-контекста, очистка цитат, префильтр.

---

## Частые проблемы

| Симптом | Причина и решение |
|---|---|
| `Google OAuth client secret not found at ...` | Нет `credentials/client_secret.json`. Скачайте JSON OAuth-клиента типа Desktop app. |
| `redirect_uri_mismatch` | Тип клиента не Desktop app или приложение открыто не на `http://localhost:8080`. |
| `Google hasn't verified this app` | Нормально для Testing/In production без верификации. Advanced → Go to app. |
| Через 7 дней перестало работать | Refresh token в Testing живёт 7 дней. Нажмите «Увійти через Google» снова или опубликуйте приложение (In production). |
| `401 not_authorized` | Токен истёк/отозван. Удалите `~/.mail-reply-assistant/tokens` и войдите заново. |
| `Ollama call failed: Connection refused` | Ollama не запущен: `ollama serve`; проверьте `app.ollama.base-url`. |
| `model not found` | Модель не скачана: `ollama pull <model>`; имя в yml должно совпадать. |
| Модель отвечает очень долго | Возьмите модель меньше (3–4B), уменьшите `num-ctx`, оставьте `think: false`, уменьшите `max-messages`. |
| `403 Local access only` | Запрос пришёл с не-loopback Host. Открывайте `http://localhost:8080`. |
| `403 Missing X-Requested-With header` | POST через curl без заголовка. Добавьте `-H 'X-Requested-With: XMLHttpRequest'`. |
| UI открылся, но пусто | Нажмите «Проаналізувати нові». Кеш пуст до первого анализа. |
| Порт 8080 занят | Измените `server.port`; OAuth redirect URI тоже изменится автоматически. |
