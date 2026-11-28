# Incident Radar

CLI-утилита для анализа NGINX access-логов. Программа читает один или несколько
источников, разбирает строки, фильтрует записи по датам и формирует отчёт
в JSON, Markdown или AsciiDoc.

## Требования

- JDK 25 или новее;
- Gradle Wrapper находится в проекте, отдельно устанавливать Gradle не нужно.

Проверить Java:

```powershell
java -version
