import { useEffect, useRef } from "react";
import * as monaco from "monaco-editor/editor";
import "monaco-editor/features/register.all";
import EditorWorker from "monaco-editor/editor/editor.worker?worker";

const JSON_LANGUAGE_ID = "yak-grpc-json";

const workerGlobal = self as typeof self & {
  MonacoEnvironment?: {
    getWorker: (workerId: string, label: string) => Worker;
  };
};

workerGlobal.MonacoEnvironment = {
  getWorker: () => new EditorWorker(),
};

if (!monaco.languages.getLanguages().some((language) => language.id === JSON_LANGUAGE_ID)) {
  monaco.languages.register({ id: JSON_LANGUAGE_ID });
  monaco.languages.setMonarchTokensProvider(JSON_LANGUAGE_ID, {
    tokenizer: {
      root: [
        [/"(?:\\\\.|[^"\\\\])*"(?=\\s*:)/, "key"],
        [/"(?:\\\\.|[^"\\\\])*"/, "string"],
        [/-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?/, "number"],
        [/\\b(?:true|false|null)\\b/, "keyword"],
        [/[{}[\\]]/, "@brackets"],
        [/[,:]/, "delimiter"],
        [/\\s+/, "white"],
      ],
    },
  });
  monaco.languages.setLanguageConfiguration(JSON_LANGUAGE_ID, {
    brackets: [["{", "}"], ["[", "]"]],
    autoClosingPairs: [
      { open: "{", close: "}" },
      { open: "[", close: "]" },
      { open: '"', close: '"' },
    ],
    surroundingPairs: [
      { open: "{", close: "}" },
      { open: "[", close: "]" },
      { open: '"', close: '"' },
    ],
  });
}

export function GrpcJsonCodeEditor({
  value,
  readOnly,
  onChange,
  ariaLabel,
}: {
  value: string;
  readOnly: boolean;
  onChange: (value: string) => void;
  ariaLabel: string;
}) {
  const containerRef = useRef<HTMLDivElement>(null);
  const editorRef = useRef<monaco.editor.IStandaloneCodeEditor | null>(null);
  const initialValueRef = useRef(value);
  const onChangeRef = useRef(onChange);
  onChangeRef.current = onChange;

  useEffect(() => {
    if (!containerRef.current) return;

    const editor = monaco.editor.create(containerRef.current, {
      value: initialValueRef.current,
      language: JSON_LANGUAGE_ID,
      theme: "vs",
      readOnly,
      automaticLayout: true,
      minimap: { enabled: false },
      fontSize: 12,
      lineHeight: 20,
      fontFamily: "Consolas, 'Cascadia Code', 'Courier New', monospace",
      tabSize: 2,
      insertSpaces: true,
      wordWrap: "on",
      scrollBeyondLastLine: false,
      renderLineHighlight: "line",
      cursorBlinking: "smooth",
      smoothScrolling: true,
      contextmenu: true,
      padding: { top: 10, bottom: 10 },
      ariaLabel,
      overviewRulerBorder: false,
      scrollbar: {
        verticalScrollbarSize: 9,
        horizontalScrollbarSize: 9,
        useShadows: false,
      },
    });

    editorRef.current = editor;
    const subscription = editor.onDidChangeModelContent(() => {
      onChangeRef.current(editor.getValue());
    });

    return () => {
      subscription.dispose();
      editor.dispose();
      editorRef.current = null;
    };
  }, [ariaLabel]);

  useEffect(() => {
    const editor = editorRef.current;
    if (editor && editor.getValue() !== value) {
      editor.setValue(value);
    }
  }, [value]);

  useEffect(() => {
    editorRef.current?.updateOptions({ readOnly });
  }, [readOnly]);

  return <div ref={containerRef} className="nokey h-full min-h-0 min-w-0 w-full" />;
}
