# credentials/

Положите сюда файл `client_secret.json`, скачанный из Google Cloud Console:

1. Создайте проект и включите **Gmail API**.
2. Настройте OAuth consent screen (Audience: External, scope
   `https://www.googleapis.com/auth/gmail.readonly`).
3. Создайте **OAuth client ID** типа **Desktop app**.
4. Скачайте JSON и сохраните его как:

```
credentials/client_secret.json
```

Файл содержит секрет OAuth-клиента. Он исключён из git через `.gitignore` — не
коммитьте его и не пересылайте.

Подробная инструкция — в корневом `README.md`.
