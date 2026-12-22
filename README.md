# Afinador de Violão (6 cordas)

Aplicativo Android nativo em Kotlin puro (zero dependências externas), com visual minimalista estilo Apple, modo claro/escuro automático seguindo o sistema operacional e detecção de pitch via algoritmo YIN com buffers pré-alocados.

## Download direto do APK

Após o workflow **Build APK** concluir no GitHub Actions, basta clicar no link abaixo no Android para baixar o `.apk` diretamente:

`https://github.com/Dreeyzus/afinador-violao/releases/latest/download/Afinador.apk`

## Recursos

- **Afinação Padrão (E A D G B E)** por padrão + Drop D, ½ Tom Abaixo, 1 Tom Abaixo, Open G, Open D e DADGAD.
- **Modo Claro e Escuro automático** (`values/` e `values-night/`).
- **Medidor de régua em Canvas** (`-50¢` a `+50¢`) com suavização a 60/120fps e vibração sutil em `±3¢`.
- **Som de referência** sintetizado ao tocar em qualquer uma das 6 cordas.
- **Gerenciamento de memória e bateria:** liberação imediata do microfone em `onPause` e tela acesa apenas enquanto está ouvindo.
