import { describe, expect, it } from 'vitest';
import { readFileSync, readdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

import { formatJavaCode, type JavaFormatterSettings } from '../src/core/formatter';

const baseSettings: JavaFormatterSettings = {
  enable: true,
  printWidth: 80,
  tabWidth: 2,
  useTabs: false,
  defineParams: 'none',
  defineParamsIndent: 2,
  continuationIndent: 2,
  caseIndent: 1,
  spaceBeforeMethodParen: false,
  keepBlankLines: 1,
  endOfLine: 'lf',
};

const fixturesDir = resolve(dirname(fileURLToPath(import.meta.url)), 'fixtures');

describe('formatJavaCode', () => {
  it('formats indentation by braces with spaces', () => {
    const source = 'class A{\npublic void run(){\nif(true){\ncall();\n}\n}\n}';

    const result = formatJavaCode(source, baseSettings);

    expect(result).toBe(['class A{', '  public void run(){', '    if(true){', '      call();', '    }', '  }', '}'].join('\n'));
  });

  it('uses tabs when useTabs is enabled', () => {
    const source = 'class A{\nvoid run(){\ncall();\n}\n}';

    const result = formatJavaCode(source, {
      ...baseSettings,
      useTabs: true,
    });

    expect(result).toContain('\n\tvoid run(){');
    expect(result).toContain('\n\t\tcall();');
  });

  it('respects printWidth by wrapping long lines', () => {
    const source = 'class A{\nvoid run(){\nString msg = "a b c d e f g h i j k l m n o p";\n}\n}';

    const result = formatJavaCode(source, {
      ...baseSettings,
      printWidth: 24,
    });

    expect(result.split('\n').length).toBeGreaterThan(source.split('\n').length);
  });

  it('applies CRLF end of line', () => {
    const source = 'class A{\nvoid run(){\ncall();\n}\n}';

    const result = formatJavaCode(source, {
      ...baseSettings,
      endOfLine: 'crlf',
    });

    expect(result.includes('\r\n')).toBe(true);
    expect(result.includes('\n')).toBe(true);
  });

  it('indents switch case body one extra level', () => {
    const source = 'class A{\nvoid run(int a){\nswitch(a){\ncase 1:\ncall();\nbreak;\ndefault:\nother();\n}\n}\n}';

    const result = formatJavaCode(source, baseSettings);

    expect(result).toBe(
      [
        'class A{',
        '  void run(int a){',
        '    switch(a){',
        '      case 1:',
        '        call();',
        '        break;',
        '      default:',
        '        other();',
        '    }',
        '  }',
        '}',
      ].join('\n'),
    );
  });

  it('applies configurable caseIndent', () => {
    const source = 'class A{\nvoid run(int a){\nswitch(a){\ncase 1:\ncall();\nbreak;\n}\n}\n}';

    const result = formatJavaCode(source, {
      ...baseSettings,
      caseIndent: 2,
    });

    expect(result).toBe(
      [
        'class A{',
        '  void run(int a){',
        '    switch(a){',
        '      case 1:',
        '          call();',
        '          break;',
        '    }',
        '  }',
        '}',
      ].join('\n'),
    );
  });

  it('applies configurable continuationIndent on wrapped lines', () => {
    const source = 'class A{\nvoid run(){\nString line = one.two.three.four.five.six.seven.eight.nine.ten;\n}\n}';

    const result = formatJavaCode(source, {
      ...baseSettings,
      printWidth: 40,
      continuationIndent: 3,
    });

    expect(result).toContain('\n          .five');
  });

  it('supports spacing before method parentheses', () => {
    const source = 'class A{\nvoid run(){\ncall();\nif(true){\nnext();\n}\n}\n}';

    const result = formatJavaCode(source, {
      ...baseSettings,
      spaceBeforeMethodParen: true,
    });

    expect(result).toContain('void run (){');
    expect(result).toContain('call ();');
    expect(result).toContain('if(true){');
  });

  it('formats long method parameters one-per-line with declaration-relative indentation', () => {
    const source =
      'private static void handleAuthenticationOptions(Map<String, Object> body, HttpExchange exchange, VeryLongTypeName parameterThree) throws IOException{';

    const result = formatJavaCode(source, {
      ...baseSettings,
      printWidth: 70,
      defineParams: 'newline',
      defineParamsIndent: 2,
    });

    expect(result).toBe(
      [
        'private static void handleAuthenticationOptions(',
        '  Map<String, Object> body,',
        '  HttpExchange exchange,',
        '  VeryLongTypeName parameterThree',
        ') throws IOException{',
      ].join('\n'),
    );
  });

  it('forces inline parameters when defineParams is inline', () => {
    const source =
      'private static void handleAuthenticationOptions(Map<String, Object> body, HttpExchange exchange, VeryLongTypeName parameterThree) throws IOException{';

    const result = formatJavaCode(source, {
      ...baseSettings,
      printWidth: 40,
      defineParams: 'inline',
    });

    expect(result).toBe(source);
  });

  it('uses defineParamsIndent when defineParams is newline', () => {
    const source =
      'private static void handleAuthenticationOptions(Map<String, Object> body, HttpExchange exchange, VeryLongTypeName parameterThree) throws IOException{';

    const result = formatJavaCode(source, {
      ...baseSettings,
      printWidth: 70,
      defineParams: 'newline',
      defineParamsIndent: 3,
    });

    expect(result).toContain('\n   Map<String, Object> body,');
    expect(result).toContain('\n   HttpExchange exchange,');
    expect(result).toContain('\n   VeryLongTypeName parameterThree');
  });

  it('keeps continuationIndent behavior for call arguments when defineParams is newline', () => {
    const source = 'sendJson(exchange, statusCode: 404, mapOf(...entries: "error", mapOf(...entries: "code", "credential_not_found")));';

    const result = formatJavaCode(source, {
      ...baseSettings,
      defineParams: 'newline',
      defineParamsIndent: 0,
      printWidth: 55,
      continuationIndent: 2,
    });

    expect(result).toContain('\n    statusCode: 404,');
    expect(result).toContain('\n    mapOf(');
  });

  it('indents existing multi-line nested call arguments with one continuation level', () => {
    const source = [
      'void run(){',
      'sendJson(exchange, 200, mapOf(',
      '"user", mapOf(',
      '"roles", List.of(',
      'mapOf("id", "admin"),',
      'mapOf("id", "viewer")',
      ')',
      ')',
      '));',
      '}',
    ].join('\n');

    const result = formatJavaCode(source, {
      ...baseSettings,
      continuationIndent: 1,
    });

    expect(result).toBe(
      [
        'void run(){',
        '  sendJson(exchange, 200, mapOf(',
        '    "user", mapOf(',
        '    "roles", List.of(',
        '    mapOf("id", "admin"),',
        '    mapOf("id", "viewer")',
        '    )',
        '    )',
        '  ));',
        '}',
      ].join('\n'),
    );
  });

  it('does not add continuation-depth indentation for multiline declaration headers', () => {
    const source = ['class A{', 'private static void run(', 'String first,', 'String second', '){', '}', '}'].join('\n');

    const result = formatJavaCode(source, {
      ...baseSettings,
      continuationIndent: 2,
    });

    expect(result).toBe(['class A{', '  private static void run(', '  String first,', '  String second', '  ){', '  }', '}'].join('\n'));
  });

  it('applies continuation indentation for return call argument lists', () => {
    const source = ['class A{', 'Map<String, Object> run(){', 'return mapOf(', '"k1", "v1",', '"k2", "v2"', ');', '}', '}'].join('\n');

    const result = formatJavaCode(source, {
      ...baseSettings,
      continuationIndent: 1,
    });

    expect(result).toBe(
      ['class A{', '  Map<String, Object> run(){', '    return mapOf(', '      "k1", "v1",', '      "k2", "v2"', '    );', '  }', '}'].join(
        '\n',
      ),
    );
  });

  it('does not treat braces inside strings and comments as block braces', () => {
    const source = ['class A{', 'void run(){', 'String x = "{";', '// }', 'if(true){', 'call();', '}', '}', '}'].join('\n');

    const result = formatJavaCode(source, baseSettings);

    expect(result).toBe(
      ['class A{', '  void run(){', '    String x = "{";', '    // }', '    if(true){', '      call();', '    }', '  }', '}'].join('\n'),
    );
  });

  it('limits consecutive blank lines by keepBlankLines', () => {
    const source = ['class A{', '', '', '', 'void run(){', 'call();', '}', '}'].join('\n');

    const result = formatJavaCode(source, {
      ...baseSettings,
      keepBlankLines: 0,
    });

    expect(result).toBe(['class A{', '  void run(){', '    call();', '  }', '}'].join('\n'));
  });

  it('handles switch arrow, record, sealed, annotations and text blocks', () => {
    const source = [
      'public sealed interface Shape permits Circle,Rectangle{',
      '@Deprecated',
      'record Circle(double radius)implements Shape{}',
      'static int score(int n){',
      'switch(n){',
      'case 1 -> 1;',
      'default -> {',
      'String json = """',
      '{',
      '  "v": 1',
      '}',
      '""";',
      'yield n+1;',
      '}',
      '}',
      '}',
      '}',
    ].join('\n');

    const result = formatJavaCode(source, baseSettings);

    expect(result).toContain('public sealed interface Shape permits Circle, Rectangle{');
    expect(result).toContain('record Circle(double radius)implements Shape{}');
    expect(result).toContain('case 1 -> 1;');
    expect(result).toContain('"""');
  });

  it('matches golden fixtures', () => {
    const inputFiles = readdirSync(fixturesDir)
      .filter((file) => file.endsWith('.input.java'))
      .sort();

    expect(inputFiles.length).toBeGreaterThan(0);

    for (const inputFile of inputFiles) {
      const fixtureName = inputFile.replace('.input.java', '');
      const expectedFile = `${fixtureName}.output.java`;

      const source = readFileSync(resolve(fixturesDir, inputFile), 'utf8');
      const expected = readFileSync(resolve(fixturesDir, expectedFile), 'utf8');

      const result = formatJavaCode(source, {
        ...baseSettings,
        printWidth: 120,
      });

      expect(result.trimEnd()).toBe(expected.trimEnd());
    }
  });
});
