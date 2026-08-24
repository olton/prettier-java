import * as vscode from 'vscode';
import { DEFAULT_SETTINGS, formatJavaCode, type DefailneParamsMode, type EndOfLineSetting, type JavaFormatterSettings } from './formatter';

function getSettings(): JavaFormatterSettings {
  const config = vscode.workspace.getConfiguration('prettierjava');
  return {
    enable: config.get<boolean>('enable', DEFAULT_SETTINGS.enable),
    printWidth: config.get<number>('printWidth', DEFAULT_SETTINGS.printWidth),
    tabWidth: config.get<number>('tabWidth', DEFAULT_SETTINGS.tabWidth),
    useTabs: config.get<boolean>('useTabs', DEFAULT_SETTINGS.useTabs),
    defailneParams: config.get<DefailneParamsMode>('defailneParams', DEFAULT_SETTINGS.defailneParams),
    defailneParamsIndent: config.get<number>('defailneParamsIndent', DEFAULT_SETTINGS.defailneParamsIndent),
    continuationIndent: config.get<number>('continuationIndent', DEFAULT_SETTINGS.continuationIndent),
    caseIndent: config.get<number>('caseIndent', DEFAULT_SETTINGS.caseIndent),
    spaceBeforeMethodParen: config.get<boolean>('spaceBeforeMethodParen', DEFAULT_SETTINGS.spaceBeforeMethodParen),
    keepBlankLines: config.get<number>('keepBlankLines', DEFAULT_SETTINGS.keepBlankLines),
    endOfLine: config.get<EndOfLineSetting>('endOfLine', DEFAULT_SETTINGS.endOfLine),
  };
}

function registerCommands(context: vscode.ExtensionContext): void {
  context.subscriptions.push(
    vscode.commands.registerCommand('prettierjava.format', async () => {
      await vscode.commands.executeCommand('editor.action.formatDocument');
    }),
  );

  context.subscriptions.push(
    vscode.commands.registerCommand('prettierjava.setAsDefaultFormatter', async () => {
      await vscode.workspace.getConfiguration('[java]').update('editor.defaultFormatter', 'SerhiiPimenov.prettier-java', true);

      void vscode.window.showInformationMessage('PrettierJava is set as default formatter for Java.');
    }),
  );
}

export function activate(context: vscode.ExtensionContext) {
  registerCommands(context);

  const provider = vscode.languages.registerDocumentFormattingEditProvider('java', {
    provideDocumentFormattingEdits(document: vscode.TextDocument): vscode.TextEdit[] {
      const settings = getSettings();

      if (!settings.enable) {
        return [];
      }

      const source = document.getText();
      const formatted = formatJavaCode(source, settings);

      if (source === formatted) {
        return [];
      }

      const fullRange = new vscode.Range(document.positionAt(0), document.positionAt(source.length));
      return [vscode.TextEdit.replace(fullRange, formatted)];
    },
  });

  context.subscriptions.push(provider);

  const rangeProvider = vscode.languages.registerDocumentRangeFormattingEditProvider('java', {
    provideDocumentRangeFormattingEdits(document: vscode.TextDocument, range: vscode.Range): vscode.TextEdit[] {
      const settings = getSettings();

      if (!settings.enable) {
        return [];
      }

      const source = document.getText(range);
      const formatted = formatJavaCode(source, settings);

      if (source === formatted) {
        return [];
      }

      return [vscode.TextEdit.replace(range, formatted)];
    },
  });

  context.subscriptions.push(rangeProvider);
}

export function deactivate() {}
