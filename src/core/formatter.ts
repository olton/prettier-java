export type EndOfLineSetting = 'lf' | 'crlf' | 'cr' | 'auto';
export type DefineParamsMode = 'none' | 'inline' | 'newline';

export interface JavaFormatterSettings {
  enable: boolean;
  printWidth: number;
  tabWidth: number;
  useTabs: boolean;
  defineParams: DefineParamsMode;
  defineParamsIndent: number;
  continuationIndent: number;
  caseIndent: number;
  spaceBeforeMethodParen: boolean;
  keepBlankLines: number;
  endOfLine: EndOfLineSetting;
}

export const DEFAULT_SETTINGS: JavaFormatterSettings = {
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

const CONTROL_PARENS_KEYWORDS = new Set([
  'if',
  'for',
  'while',
  'switch',
  'catch',
  'synchronized',
  'return',
  'throw',
  'new',
  'assert',
  'record',
]);

type CaseLabelType = 'colon' | 'arrow' | null;

interface LineSegment {
  text: string;
  indentOffset: number;
  indentChars?: number;
}

class JavaFormatter {
  public format(text: string, settings: JavaFormatterSettings): string {
    const source = text.replace(/\r\n?|\u2028|\u2029/g, '\n');
    const lines = source.split('\n');
    const output: string[] = [];

    let indentLevel = 0;
    let continuationDepth = 0;
    let inBlockComment = false;
    let blankLineRun = 0;
    let activeCaseIndent: number | null = null;

    for (const rawLine of lines) {
      const trimmed = rawLine.trim();

      if (trimmed.length === 0) {
        const maxBlankLines = Math.max(0, settings.keepBlankLines);
        if (output.length > 0 && blankLineRun < maxBlankLines) {
          output.push('');
          blankLineRun += 1;
        }
        continue;
      }

      blankLineRun = 0;

      const leadingClosers = this.countLeadingClosers(trimmed);
      const currentIndent = Math.max(0, indentLevel - leadingClosers);
      const leadingContinuationClosers = this.countLeadingContinuationClosers(trimmed);
      const continuationIndentLevel =
        Math.max(0, continuationDepth - leadingContinuationClosers) > 0 ? Math.max(0, settings.continuationIndent) : 0;
      const caseLabelType = this.getCaseLabelType(trimmed);
      const isCaseLabel = caseLabelType !== null;
      const shouldIndentCaseBody =
        activeCaseIndent !== null && !isCaseLabel && !trimmed.startsWith('}') && currentIndent >= activeCaseIndent;
      const effectiveIndentBase = shouldIndentCaseBody ? currentIndent + Math.max(0, settings.caseIndent) : currentIndent;
      const effectiveIndent = effectiveIndentBase + continuationIndentLevel;

      const normalized = this.normalizeInlineSpacing(trimmed, inBlockComment, settings);
      const segments = this.layoutLine(normalized, settings.printWidth, effectiveIndent, settings);

      for (const segment of segments) {
        output.push(
          this.makeIndent(effectiveIndent + segment.indentOffset, settings) +
            this.makeCharIndent(segment.indentChars ?? 0, settings) +
            segment.text,
        );
      }

      const stats = this.scanBraces(trimmed, inBlockComment);
      const continuationStats = this.scanContinuationDelimiters(trimmed, inBlockComment);
      indentLevel = Math.max(0, indentLevel + stats.openCount - stats.closeCount);
      continuationDepth = Math.max(0, continuationDepth + continuationStats.openCount - continuationStats.closeCount);
      inBlockComment = stats.endsInBlockComment;

      if (caseLabelType === 'colon') {
        activeCaseIndent = currentIndent;
      }

      if (caseLabelType === 'arrow') {
        activeCaseIndent = null;
      }

      if (this.isCaseTerminator(trimmed) || trimmed.startsWith('}')) {
        activeCaseIndent = null;
      }
    }

    const eol = this.resolveEol(settings.endOfLine, text);
    return output.join(eol);
  }

  private makeIndent(indentLevel: number, settings: JavaFormatterSettings): string {
    if (settings.useTabs) {
      return '\t'.repeat(indentLevel);
    }

    return ' '.repeat(indentLevel * settings.tabWidth);
  }

  private makeCharIndent(chars: number, settings: JavaFormatterSettings): string {
    const width = Math.max(0, Math.trunc(chars));
    if (width === 0) {
      return '';
    }

    if (!settings.useTabs) {
      return ' '.repeat(width);
    }

    const tabs = Math.floor(width / settings.tabWidth);
    const spaces = width % settings.tabWidth;
    return '\t'.repeat(tabs) + ' '.repeat(spaces);
  }

  private resolveEol(endOfLine: EndOfLineSetting, originalText: string): string {
    if (endOfLine === 'lf') {
      return '\n';
    }

    if (endOfLine === 'crlf') {
      return '\r\n';
    }

    if (endOfLine === 'cr') {
      return '\r';
    }

    if (originalText.includes('\r\n')) {
      return '\r\n';
    }

    if (originalText.includes('\r')) {
      return '\r';
    }

    return '\n';
  }

  private countLeadingClosers(line: string): number {
    let count = 0;
    for (let i = 0; i < line.length; i += 1) {
      if (line[i] === '}') {
        count += 1;
        continue;
      }
      break;
    }

    return count;
  }

  private countLeadingContinuationClosers(line: string): number {
    let count = 0;
    for (let i = 0; i < line.length; i += 1) {
      const ch = line[i];
      if (ch === ')' || ch === ']') {
        count += 1;
        continue;
      }
      break;
    }

    return count;
  }

  private getCaseLabelType(line: string): CaseLabelType {
    if (!/^(case\b|default\b)/.test(line)) {
      return null;
    }

    if (line.includes('->')) {
      return 'arrow';
    }

    if (line.includes(':')) {
      return 'colon';
    }

    return null;
  }

  private isCaseTerminator(line: string): boolean {
    return /^(break|continue|return|throw|yield)\b/.test(line);
  }

  private normalizeInlineSpacing(line: string, startsInBlockComment: boolean, settings: JavaFormatterSettings): string {
    const out: string[] = [];
    let pendingSpace = false;
    let inString = false;
    let inTextBlock = false;
    let stringQuote = '"';
    let escaped = false;
    let inLineComment = false;
    let inBlockComment = startsInBlockComment;

    const pushPendingSpace = () => {
      if (!pendingSpace) {
        return;
      }

      const last = out[out.length - 1];
      if (out.length > 0 && last !== ' ' && !'([{'.includes(last)) {
        out.push(' ');
      }
      pendingSpace = false;
    };

    for (let i = 0; i < line.length; i += 1) {
      const ch = line[i];
      const next = i + 1 < line.length ? line[i + 1] : '';
      const next2 = i + 2 < line.length ? line[i + 2] : '';

      if (inLineComment) {
        out.push(ch);
        continue;
      }

      if (inTextBlock) {
        out.push(ch);
        if (ch === '"' && next === '"' && next2 === '"') {
          out.push(next, next2);
          inTextBlock = false;
          i += 2;
        }
        continue;
      }

      if (inString) {
        out.push(ch);
        if (!escaped && ch === stringQuote) {
          inString = false;
        }
        escaped = !escaped && ch === '\\';
        continue;
      }

      if (ch === '"' && next === '"' && next2 === '"') {
        pushPendingSpace();
        out.push(ch, next, next2);
        inTextBlock = true;
        i += 2;
        continue;
      }

      if (inBlockComment) {
        out.push(ch);
        if (ch === '*' && next === '/') {
          out.push(next);
          inBlockComment = false;
          i += 1;
        }
        continue;
      }

      if (ch === '/' && next === '/') {
        pushPendingSpace();
        out.push(ch, next);
        inLineComment = true;
        i += 1;
        continue;
      }

      if (ch === '/' && next === '*') {
        pushPendingSpace();
        out.push(ch, next);
        inBlockComment = true;
        i += 1;
        continue;
      }

      if (ch === '"' || ch === "'") {
        pushPendingSpace();
        out.push(ch);
        inString = true;
        stringQuote = ch;
        escaped = false;
        continue;
      }

      if (ch === ' ' || ch === '\t') {
        pendingSpace = true;
        continue;
      }

      if (',;)]}'.includes(ch)) {
        if (out[out.length - 1] === ' ') {
          out.pop();
        }
        out.push(ch);
        pendingSpace = ch === ',';
        continue;
      }

      if (ch === '(') {
        const methodLike = this.isMethodParenContext(out);

        if (settings.spaceBeforeMethodParen && methodLike) {
          if (out.length > 0 && out[out.length - 1] !== ' ') {
            out.push(' ');
          }
        } else if (out[out.length - 1] === ' ') {
          out.pop();
        }

        out.push(ch);
        pendingSpace = false;
        continue;
      }

      if ('[{'.includes(ch)) {
        if (out[out.length - 1] === ' ') {
          out.pop();
        }
        out.push(ch);
        pendingSpace = false;
        continue;
      }

      pushPendingSpace();
      out.push(ch);
    }

    return out.join('').trimEnd();
  }

  private isMethodParenContext(out: string[]): boolean {
    let end = out.length - 1;
    while (end >= 0 && out[end] === ' ') {
      end -= 1;
    }

    if (end < 0 || !/[A-Za-z0-9_$]/.test(out[end])) {
      return false;
    }

    let start = end;
    while (start >= 0 && /[A-Za-z0-9_$]/.test(out[start])) {
      start -= 1;
    }

    const word = out.slice(start + 1, end + 1).join('');
    const prefix = start >= 0 ? out[start] : '';

    if (prefix === '@') {
      return false;
    }

    return !CONTROL_PARENS_KEYWORDS.has(word);
  }

  private layoutLine(line: string, printWidth: number, indentLevel: number, settings: JavaFormatterSettings): LineSegment[] {
    const parameterLayout = this.layoutMethodParameters(line, printWidth, indentLevel, settings);
    if (parameterLayout !== null) {
      return parameterLayout;
    }

    const wrappedLines = this.wrapLine(line, printWidth, indentLevel, settings);
    return wrappedLines.map((text, index) => ({
      text,
      indentOffset: index > 0 ? Math.max(0, settings.continuationIndent) : 0,
    }));
  }

  private layoutMethodParameters(
    line: string,
    printWidth: number,
    indentLevel: number,
    settings: JavaFormatterSettings,
  ): LineSegment[] | null {
    const openParen = line.indexOf('(');
    if (openParen < 0) {
      return null;
    }

    const beforeParen = line.slice(0, openParen);
    if (!this.isMethodParenContext(beforeParen.split(''))) {
      return null;
    }

    const closeParen = this.findMatchingParen(line, openParen);
    if (closeParen < 0) {
      return null;
    }

    const inside = line.slice(openParen + 1, closeParen).trim();
    if (inside.length === 0) {
      return null;
    }

    const params = this.splitTopLevelCommaSeparated(inside);
    const requestedMode = settings.defineParams;
    const tail = line.slice(closeParen).trim();
    const afterCloseParen = line.slice(closeParen + 1).trimStart();
    const isDeclarationContext = this.isMethodDeclarationContext(beforeParen, afterCloseParen);
    const mode: DefineParamsMode = isDeclarationContext ? requestedMode : 'none';

    if (mode === 'inline') {
      return [{ text: line, indentOffset: 0 }];
    }

    if (params.length < 2 && mode !== 'newline') {
      return null;
    }

    const widthBudget = this.getLineWidthBudget(printWidth, indentLevel, settings);
    if (mode === 'none' && line.length <= widthBudget) {
      return null;
    }

    const header = `${beforeParen.trimEnd()}(`;
    const continuationIndent = Math.max(0, settings.continuationIndent);
    const newlineParamIndentChars = Math.max(0, settings.defineParamsIndent);

    const segments: LineSegment[] = [{ text: header, indentOffset: 0 }];

    for (let i = 0; i < params.length; i += 1) {
      const suffix = i < params.length - 1 ? ',' : '';
      segments.push({
        text: `${params[i]}${suffix}`,
        indentOffset: mode === 'newline' ? 0 : continuationIndent,
        indentChars: mode === 'newline' ? newlineParamIndentChars : 0,
      });
    }

    segments.push({ text: tail, indentOffset: 0 });
    return segments;
  }

  private isMethodDeclarationContext(beforeParen: string, tailAfterParen: string): boolean {
    const normalizedTail = tailAfterParen.trimStart();
    const startsBlock = normalizedTail.startsWith('{');
    const startsThrows = normalizedTail.startsWith('throws ');
    const startsSemicolon = normalizedTail.startsWith(';');
    const tailLooksLikeDeclaration = startsBlock || startsSemicolon || startsThrows;

    if (!tailLooksLikeDeclaration) {
      return false;
    }

    const prefix = beforeParen.trim();
    if (prefix.length === 0) {
      return false;
    }

    if (startsSemicolon && !/\s/.test(prefix)) {
      return false;
    }

    // Exclude obvious expressions such as assignments or returns.
    if (/=|\breturn\b/.test(prefix)) {
      return false;
    }

    return true;
  }

  private findMatchingParen(line: string, openParenIndex: number): number {
    let depth = 0;
    let inString = false;
    let stringQuote = '"';
    let escaped = false;

    for (let i = openParenIndex; i < line.length; i += 1) {
      const ch = line[i];

      if (inString) {
        if (!escaped && ch === stringQuote) {
          inString = false;
        }
        escaped = !escaped && ch === '\\';
        continue;
      }

      if (ch === '"' || ch === "'") {
        inString = true;
        stringQuote = ch;
        escaped = false;
        continue;
      }

      if (ch === '(') {
        depth += 1;
        continue;
      }

      if (ch === ')') {
        depth -= 1;
        if (depth === 0) {
          return i;
        }
      }
    }

    return -1;
  }

  private splitTopLevelCommaSeparated(value: string): string[] {
    const result: string[] = [];
    let start = 0;
    let parenDepth = 0;
    let angleDepth = 0;
    let bracketDepth = 0;
    let braceDepth = 0;
    let inString = false;
    let stringQuote = '"';
    let escaped = false;

    for (let i = 0; i < value.length; i += 1) {
      const ch = value[i];

      if (inString) {
        if (!escaped && ch === stringQuote) {
          inString = false;
        }
        escaped = !escaped && ch === '\\';
        continue;
      }

      if (ch === '"' || ch === "'") {
        inString = true;
        stringQuote = ch;
        escaped = false;
        continue;
      }

      if (ch === '(') {
        parenDepth += 1;
        continue;
      }

      if (ch === ')') {
        parenDepth -= 1;
        continue;
      }

      if (ch === '<') {
        angleDepth += 1;
        continue;
      }

      if (ch === '>') {
        angleDepth = Math.max(0, angleDepth - 1);
        continue;
      }

      if (ch === '[') {
        bracketDepth += 1;
        continue;
      }

      if (ch === ']') {
        bracketDepth -= 1;
        continue;
      }

      if (ch === '{') {
        braceDepth += 1;
        continue;
      }

      if (ch === '}') {
        braceDepth -= 1;
        continue;
      }

      const topLevel = parenDepth === 0 && angleDepth === 0 && bracketDepth === 0 && braceDepth === 0;
      if (ch === ',' && topLevel) {
        result.push(value.slice(start, i).trim());
        start = i + 1;
      }
    }

    result.push(value.slice(start).trim());
    return result.filter((part) => part.length > 0);
  }

  private wrapLine(line: string, printWidth: number, indentLevel: number, settings: JavaFormatterSettings): string[] {
    if (printWidth <= 0) {
      return [line];
    }

    const firstLineMaxWidth = this.getLineWidthBudget(printWidth, indentLevel, settings);
    if (line.length <= firstLineMaxWidth) {
      return [line];
    }

    const result: string[] = [];
    let remaining = line;

    let lineIndex = 0;

    while (
      remaining.length > this.getLineWidthBudget(printWidth, indentLevel + (lineIndex > 0 ? settings.continuationIndent : 0), settings)
    ) {
      const currentWidth = this.getLineWidthBudget(printWidth, indentLevel + (lineIndex > 0 ? settings.continuationIndent : 0), settings);
      const breakAt = this.findBreakPosition(remaining, currentWidth);
      if (breakAt <= 0) {
        break;
      }

      result.push(remaining.slice(0, breakAt).trimEnd());
      remaining = remaining.slice(breakAt).trimStart();
      lineIndex += 1;
    }

    result.push(remaining);
    return result;
  }

  private getLineWidthBudget(printWidth: number, indentLevel: number, settings: JavaFormatterSettings): number {
    return Math.max(printWidth - this.makeIndent(Math.max(0, indentLevel), settings).length, 20);
  }

  private findBreakPosition(line: string, maxWidth: number): number {
    let inString = false;
    let inTextBlock = false;
    let stringQuote = '"';
    let escaped = false;
    let inLineComment = false;
    let inBlockComment = false;
    let lastBreak = -1;

    const limit = Math.min(maxWidth, line.length - 1);

    for (let i = 0; i <= limit; i += 1) {
      const ch = line[i];
      const next = i + 1 < line.length ? line[i + 1] : '';
      const next2 = i + 2 < line.length ? line[i + 2] : '';

      if (inLineComment) {
        break;
      }

      if (inTextBlock) {
        if (ch === '"' && next === '"' && next2 === '"') {
          inTextBlock = false;
          i += 2;
        }
        continue;
      }

      if (inString) {
        if (!escaped && ch === stringQuote) {
          inString = false;
        }
        escaped = !escaped && ch === '\\';
        continue;
      }

      if (ch === '"' && next === '"' && next2 === '"') {
        inTextBlock = true;
        i += 2;
        continue;
      }

      if (inBlockComment) {
        if (ch === '*' && next === '/') {
          inBlockComment = false;
          i += 1;
        }
        continue;
      }

      if (ch === '/' && next === '/') {
        inLineComment = true;
        continue;
      }

      if (ch === '/' && next === '*') {
        inBlockComment = true;
        i += 1;
        continue;
      }

      if (ch === '"' || ch === "'") {
        inString = true;
        stringQuote = ch;
        escaped = false;
        continue;
      }

      if (ch === ' ' || ch === ',') {
        lastBreak = i;
      }

      if (ch === '.' && i > 0 && i < line.length - 1 && /[A-Za-z_$]/.test(line[i + 1])) {
        lastBreak = i;
      }

      if (ch === '>' && next === '>') {
        lastBreak = i;
      }
    }

    return lastBreak;
  }

  private scanBraces(
    line: string,
    startsInBlockComment: boolean,
  ): {
    openCount: number;
    closeCount: number;
    endsInBlockComment: boolean;
  } {
    let openCount = 0;
    let closeCount = 0;
    let inString = false;
    let inTextBlock = false;
    let stringQuote = '"';
    let escaped = false;
    let inLineComment = false;
    let inBlockComment = startsInBlockComment;

    for (let i = 0; i < line.length; i += 1) {
      const ch = line[i];
      const next = i + 1 < line.length ? line[i + 1] : '';
      const next2 = i + 2 < line.length ? line[i + 2] : '';

      if (inLineComment) {
        break;
      }

      if (inTextBlock) {
        if (ch === '"' && next === '"' && next2 === '"') {
          inTextBlock = false;
          i += 2;
        }
        continue;
      }

      if (inString) {
        if (!escaped && ch === stringQuote) {
          inString = false;
        }
        escaped = !escaped && ch === '\\';
        continue;
      }

      if (ch === '"' && next === '"' && next2 === '"') {
        inTextBlock = true;
        i += 2;
        continue;
      }

      if (inBlockComment) {
        if (ch === '*' && next === '/') {
          inBlockComment = false;
          i += 1;
        }
        continue;
      }

      if (ch === '/' && next === '/') {
        inLineComment = true;
        continue;
      }

      if (ch === '/' && next === '*') {
        inBlockComment = true;
        i += 1;
        continue;
      }

      if (ch === '"' || ch === "'") {
        inString = true;
        stringQuote = ch;
        escaped = false;
        continue;
      }

      if (ch === '{') {
        openCount += 1;
      } else if (ch === '}') {
        closeCount += 1;
      }
    }

    return {
      openCount,
      closeCount,
      endsInBlockComment: inBlockComment,
    };
  }

  private scanContinuationDelimiters(
    line: string,
    startsInBlockComment: boolean,
  ): {
    openCount: number;
    closeCount: number;
  } {
    let openCount = 0;
    let closeCount = 0;
    let inString = false;
    let inTextBlock = false;
    let stringQuote = '"';
    let escaped = false;
    let inLineComment = false;
    let inBlockComment = startsInBlockComment;

    for (let i = 0; i < line.length; i += 1) {
      const ch = line[i];
      const next = i + 1 < line.length ? line[i + 1] : '';
      const next2 = i + 2 < line.length ? line[i + 2] : '';

      if (inLineComment) {
        break;
      }

      if (inTextBlock) {
        if (ch === '"' && next === '"' && next2 === '"') {
          inTextBlock = false;
          i += 2;
        }
        continue;
      }

      if (inString) {
        if (!escaped && ch === stringQuote) {
          inString = false;
        }
        escaped = !escaped && ch === '\\';
        continue;
      }

      if (ch === '"' && next === '"' && next2 === '"') {
        inTextBlock = true;
        i += 2;
        continue;
      }

      if (inBlockComment) {
        if (ch === '*' && next === '/') {
          inBlockComment = false;
          i += 1;
        }
        continue;
      }

      if (ch === '/' && next === '/') {
        inLineComment = true;
        continue;
      }

      if (ch === '/' && next === '*') {
        inBlockComment = true;
        i += 1;
        continue;
      }

      if (ch === '"' || ch === "'") {
        inString = true;
        stringQuote = ch;
        escaped = false;
        continue;
      }

      if (ch === '(') {
        if (!this.isDeclarationStyleContinuationOpenParen(line, i)) {
          openCount += 1;
        }
      } else if (ch === '[') {
        openCount += 1;
      } else if (ch === ')' || ch === ']') {
        closeCount += 1;
      }
    }

    return {
      openCount,
      closeCount,
    };
  }

  private isDeclarationStyleContinuationOpenParen(line: string, parenIndex: number): boolean {
    const afterParen = line.slice(parenIndex + 1).trim();
    if (afterParen.length > 0) {
      return false;
    }

    const beforeParen = line.slice(0, parenIndex).trimEnd();
    if (beforeParen.length === 0) {
      return false;
    }

    if (!this.isMethodParenContext(beforeParen.split(''))) {
      return false;
    }

    if (beforeParen.includes('(') || beforeParen.includes(')')) {
      return false;
    }

    if (/\b(return|throw|new|if|for|while|switch|catch|synchronized|assert)\b/.test(beforeParen)) {
      return false;
    }

    if (this.hasTopLevelCommaOutsideAngles(beforeParen)) {
      return false;
    }

    if (/[=?:]/.test(beforeParen)) {
      return false;
    }

    const looksLikeModifierLedDeclaration = /^(public|protected|private|static|final|abstract|synchronized|native|strictfp|default)\b/.test(
      beforeParen,
    );
    const looksLikeTypeDeclaration = /^(class|interface|enum|record)\b/.test(beforeParen);
    const hasWhitespace = /\s/.test(beforeParen);

    return looksLikeModifierLedDeclaration || looksLikeTypeDeclaration || hasWhitespace;
  }

  private hasTopLevelCommaOutsideAngles(value: string): boolean {
    let angleDepth = 0;

    for (let i = 0; i < value.length; i += 1) {
      const ch = value[i];
      if (ch === '<') {
        angleDepth += 1;
        continue;
      }

      if (ch === '>') {
        angleDepth = Math.max(0, angleDepth - 1);
        continue;
      }

      if (ch === ',' && angleDepth === 0) {
        return true;
      }
    }

    return false;
  }
}

export function formatJavaCode(text: string, settings: JavaFormatterSettings): string {
  const formatter = new JavaFormatter();
  return formatter.format(text, settings);
}
