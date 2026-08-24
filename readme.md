# Prettier Java

A lightweight and fast Java formatter for VS Code focused on readability, consistent indentation, and configurable wrapping rules.

## Features

- Format the entire Java document
- Format a selected code range (range formatting)
- Control line length (`printWidth`)
- Configure indentation (`tabWidth`, `useTabs`, `continuationIndent`)
- Control method parameter formatting (`defineParams`, `defineParamsIndent`)
- Control indentation under `case/default` (`caseIndent`)
- Control consecutive blank lines (`keepBlankLines`)
- Configure EOL (`lf`, `crlf`, `cr`, `auto`)

## Installation and Usage

1. Install dependencies:

```bash
npm install
```

2. Build the project:

```bash
npm run build
```

3. Run tests:

```bash
npm test
```

## Extension Commands

- `PrettierJava: Format` - formats the current Java document
- `PrettierJava: Set As Default Formatter` - sets this formatter as the default for Java

## Settings

All settings use the `prettierjava.` prefix:

| Setting                  | Type                        | Default | Description                                                                                              |
| ------------------------ | --------------------------- | ------- | -------------------------------------------------------------------------------------------------------- |
| `enable`                 | `boolean`                   | `true`  | Enable or disable the formatter                                                                          |
| `printWidth`             | `number`                    | `80`    | Preferred maximum line length                                                                            |
| `tabWidth`               | `number`                    | `2`     | Number of spaces per indentation level                                                                   |
| `useTabs`                | `boolean`                   | `false` | Use tabs instead of spaces                                                                               |
| `defineParams`           | `none \| inline \| newline` | `none`  | Method parameter formatting mode                                                                         |
| `defineParamsIndent`     | `number`                    | `2`     | Parameter indentation in characters when `defineParams = newline`                                        |
| `continuationIndent`     | `number`                    | `1`     | Additional indentation for wrapped continuation lines (effective spaces = continuationIndent × tabWidth) |
| `caseIndent`             | `number`                    | `1`     | Additional indentation for code inside `case/default`                                                    |
| `spaceBeforeMethodParen` | `boolean`                   | `false` | Insert a space before method declaration/call parentheses                                                |
| `keepBlankLines`         | `number`                    | `1`     | Maximum number of consecutive blank lines                                                                |
| `endOfLine`              | `lf \| crlf \| cr \| auto`  | `lf`    | Line ending style                                                                                        |

## Example Configuration

```json
{
  "prettierjava.printWidth": 100,
  "prettierjava.tabWidth": 2,
  "prettierjava.useTabs": false,
  "prettierjava.defineParams": "newline",
  "prettierjava.defineParamsIndent": 2,
  "prettierjava.continuationIndent": 1,
  "prettierjava.caseIndent": 1,
  "prettierjava.keepBlankLines": 1,
  "prettierjava.endOfLine": "lf"
}
```

## Note

This formatter is heuristic-based, so highly unusual Java syntax may still produce edge-case deviations. Core and regression scenarios are covered by tests.

---

## Contributing

Contributions are welcome. Please open issues for bugs or feature requests, and submit pull requests for improvements.

## License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details.

## Support

If you like this project, please consider supporting it:

- Star this repository on GitHub
- Sponsor this project on GitHub Sponsors
- **PayPal**: `serhii@pimenov.com.ua`
- [**Patreon**](https://www.patreon.com/metroui)
- [**Buy me a coffee**](https://buymeacoffee.com/pimenov)

---

Copyright (c) 2026 by [Serhii Pimenov](https://pimenov.com.ua). All Rights Reserved.
