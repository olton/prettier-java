# Prettier Java

Легкий і швидкий форматер Java-коду для VS Code з фокусом на читабельність, стабільні відступи та керовані правила переносу.

## Можливості

- Форматування всього Java-документа
- Форматування виділеного фрагмента (range formatting)
- Керування довжиною рядка (`printWidth`)
- Налаштування відступів (`tabWidth`, `useTabs`, `continuationIndent`)
- Керування форматуванням параметрів методів (`defailneParams`, `defailneParamsIndent`)
- Контроль відступу для `case/default` (`caseIndent`)
- Контроль порожніх рядків (`keepBlankLines`)
- Налаштування EOL (`lf`, `crlf`, `cr`, `auto`)

## Встановлення і запуск

1. Встановіть залежності:

```bash
npm install
```

2. Зберіть проєкт:

```bash
npm run build
```

3. Запустіть тести:

```bash
npm test
```

## Команди розширення

- `PrettierJava: Format` - запускає форматування поточного Java-документа
- `PrettierJava: Set As Default Formatter` - встановлює цей formatter як дефолтний для Java

## Налаштування

Усі налаштування мають префікс `prettierjava.`:

| Налаштування             | Тип                         | За замовчуванням | Опис                                                             |
| ------------------------ | --------------------------- | ---------------- | ---------------------------------------------------------------- |
| `enable`                 | `boolean`                   | `true`           | Увімкнути/вимкнути форматер                                      |
| `printWidth`             | `number`                    | `80`             | Бажана максимальна довжина рядка                                 |
| `tabWidth`               | `number`                    | `2`              | Кількість пробілів на один рівень відступу                       |
| `useTabs`                | `boolean`                   | `false`          | Використовувати таби замість пробілів                            |
| `defailneParams`         | `none \| inline \| newline` | `none`           | Режим форматування параметрів методу                             |
| `defailneParamsIndent`   | `number`                    | `2`              | Відступ у символах для параметрів при `defailneParams = newline` |
| `continuationIndent`     | `number`                    | `2`              | Додатковий відступ для перенесених continuation-рядків           |
| `caseIndent`             | `number`                    | `1`              | Додатковий відступ для коду під `case/default`                   |
| `spaceBeforeMethodParen` | `boolean`                   | `false`          | Додавати пробіл перед дужками виклику/оголошення методу          |
| `keepBlankLines`         | `number`                    | `1`              | Максимальна кількість порожніх рядків підряд                     |
| `endOfLine`              | `lf \| crlf \| cr \| auto`  | `lf`             | Тип кінця рядка                                                  |

## Приклад налаштувань

```json
{
  "prettierjava.printWidth": 100,
  "prettierjava.tabWidth": 2,
  "prettierjava.useTabs": false,
  "prettierjava.defailneParams": "newline",
  "prettierjava.defailneParamsIndent": 2,
  "prettierjava.continuationIndent": 2,
  "prettierjava.caseIndent": 1,
  "prettierjava.keepBlankLines": 1,
  "prettierjava.endOfLine": "lf"
}
```

## Примітка

Форматер побудований на евристиках, тому для дуже екзотичних синтаксичних кейсів Java можливі окремі edge-case відхилення. Базові і регресійні сценарії покриті тестами.

---

## Внесок у проєкт

Вітаються будь-які внески. Створюйте issue для багів або запитів на нові можливості та надсилайте pull request із покращеннями.

## Ліцензія

Цей проєкт ліцензовано за MIT License. Деталі дивіться у файлі [LICENSE](LICENSE).

## Підтримка

Якщо вам подобається цей проєкт, можете підтримати його:

- Поставте зірку цьому репозиторію на GitHub
- Підтримайте проєкт через GitHub Sponsors
- **PayPal**: `serhii@pimenov.com.ua`
- [**Patreon**](https://www.patreon.com/metroui)
- [**Buy me a coffee**](https://buymeacoffee.com/pimenov)

---

Авторські права (c) 2026 [Serhii Pimenov](https://pimenov.com.ua). Усі права захищено.
