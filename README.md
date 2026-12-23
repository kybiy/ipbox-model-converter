# IPBox → Arquivo Modelo (IPBox Model Converter 2.0)

Aplicativo Windows com interface gráfica para transformar o CSV do IPBox no formato do `arquivomodelo.csv`.

> [!WARNING]
> **Projeto de uso pessoal.** Este app foi feito para a minha rotina e para os meus modelos de arquivo.
> Ele pode não funcionar com outros modelos: foi feito para o CSV exportado do IPBox e para um arquivo-modelo com as colunas `DOCUMENTO`, `CEP`, `NUMERO` e `TELEFONE`.
> Não tem vínculo com o fabricante do IPBox.
> Ele é compartilhado como está, sem garantia nem suporte. Faça uma cópia dos seus arquivos e confira o resultado antes de usar.

## Baixar

**[Baixar a versão portátil 2.0.0 para Windows 64 bits (43 MB)](https://github.com/kybiy/ipbox-model-converter/raw/downloads/IPBoxModelConverter-Portable.zip)**

Não precisa instalar o app nem o Java. Extraia o ZIP inteiro em uma pasta e abra o `IPBoxModelConverter.exe`, mantendo-o junto das pastas `app` e `runtime`. O app não tem assinatura digital, então o Windows pode mostrar um aviso na primeira abertura.

## Fotos

| Tema claro | Tema escuro |
|---|---|
| ![IPBox Model Converter no tema claro](docs/tema-claro.png) | ![IPBox Model Converter no tema escuro](docs/tema-escuro.png) |

*Os dados das fotos são fictícios.*

## Como usar

1. Selecione (ou arraste para a janela) o CSV do IPBox, com cabeçalho.
2. Selecione o CSV do arquivo-modelo que contém `DOCUMENTO`, `CEP`, `NUMERO` e `TELEFONE`. O app usa somente a primeira linha, então o modelo pode ter dados de exemplo. O último modelo usado é lembrado.
3. Escolha o caminho do CSV de saída (por padrão, `ipbox_convertido.csv` na pasta da origem).
4. Deixe a codificação em `Automático (recomendado)`; se os caracteres forem lidos incorretamente, teste `Windows-1252` ou `CP850`.
5. Clique em **Converter CSV** (ou `Ctrl+Enter`). A conversão roda em segundo plano, com barra de progresso, e pode ser cancelada (`Esc`).
6. Confira o resumo, o **Relatório** e a **Pré-visualização** (primeiras 500 linhas do resultado).

Atalhos: `Ctrl+O` origem · `Ctrl+M` modelo · `Ctrl+S` destino · `Ctrl+Enter` converter · `Esc` cancelar ·
`Ctrl+T` alternar tema claro/escuro · `Ctrl+L` limpar relatório · `F1` regras.

## Regras aplicadas

- Usa a primeira linha do arquivo-modelo para definir os cabeçalhos e a ordem das colunas. As linhas de exemplo do modelo não são copiadas para o resultado.
- `DOCUMENTO`: usa o CNPJ e mantém somente os dígitos (remove `/`, `.`, `-`, espaços e outros caracteres não numéricos).
- `CEP`: mantém somente os dígitos, removendo pontos, hífens, espaços e outros caracteres não numéricos.
- `NUMERO`: remove letras e todos os caracteres não numéricos, mantendo os dígitos. Por exemplo, `12A` vira `12` e `45-B` vira `45`. Se, após a limpeza, não sobrar nenhum dígito (como `SN`, `S/N` ou campo vazio), a linha inteira é descartada.
- `TELEFONE`: combina DDD e número em uma única coluna. Remove formatação e tenta retirar o código do país `55` quando ele aparece junto ao telefone; evita duplicar o DDD quando o campo do telefone já inclui o DDD.
- Registros totalmente vazios são ignorados. Linhas sem telefone são mantidas com `TELEFONE` vazio e contabilizadas no relatório.
- O CSV de saída usa o mesmo separador do arquivo-modelo e UTF-8 com BOM para facilitar a abertura no Excel.
- Os arquivos de entrada nunca são alterados. O destino só é substituído quando a conversão termina com sucesso (inclusive se ela for cancelada).

### Preferências e logs

Ficam em `%APPDATA%\IPBoxModelConverter` (independente da pasta onde o aplicativo está):

- `settings.properties`: tema (Claro, Escuro ou Seguir o Windows), codificação, último modelo, pastas e posição da janela.
- `logs\app-0.log`: log técnico (rotativo, até 3 MB), útil para diagnosticar erros.

O menu **Ajuda › Abrir pasta de configurações e logs** abre essa pasta.

## Distribuição para Windows

O aplicativo final **não precisa de Java nem de Maven instalados**: ele inclui um runtime Java próprio.

```
dist/
├── portable/
│   ├── IPBoxModelConverter.exe     ← executável
│   ├── app/                        ← JAR do aplicativo e bibliotecas
│   └── runtime/                    ← runtime Java mínimo (jlink)
├── installer/
│   └── IPBoxModelConverter-Setup.exe   (gerado somente se o WiX Toolset estiver instalado)
└── IPBoxModelConverter-Portable.zip
```

Para compartilhar, envie o `IPBoxModelConverter-Portable.zip` (o usuário extrai e abre o `.exe`) ou o instalador.
Não envie apenas o `.exe`: ele depende das pastas `app` e `runtime`.

### Gerar uma nova versão

Requisitos para **gerar** (não para usar): JDK 25+ (com `jpackage`/`jlink`) e Maven 3.9+.
O script também encontra o JDK e o Maven que acompanham o NetBeans.

```powershell
powershell -ExecutionPolicy Bypass -File .\build-dist.ps1 -SmokeTest
```

Ou dê dois cliques em `GERAR_EXE_IPBoxModelConverter.bat`. Parâmetros do script:

| Parâmetro | Efeito |
|---|---|
| `-SmokeTest` | abre o EXE gerado, confirma que a janela aparece e que o processo encerra corretamente |
| `-SkipTests` | não executa os testes automatizados |
| `-NoInstaller` | não gera o instalador |
| `-InstallerType msi` | gera `.msi` em vez de `.exe` |

O instalador exige o [WiX Toolset](https://wixtoolset.org) (v3, ou v4+ com `wix.exe`). Ele instala por usuário
(sem precisar de administrador), cria atalhos no Menu Iniciar e na Área de Trabalho, e atualiza versões anteriores.

Para mudar a versão, altere `<version>` no `pom.xml` (somente números, ex.: `2.1.0`).

## Desenvolvimento

- Java 25 (LTS), Maven, Swing + [FlatLaf](https://www.formdev.com/flatlaf/) 3.8 (temas claro/escuro, ícones SVG).
- Abra a pasta no NetBeans (**File › Open Project**) ou em qualquer IDE com suporte a Maven.
- Classe principal: `br.com.ipboxmodelconverter.IPBoxModelConverterApp`.
- `mvn clean verify` compila e executa os testes. O JAR e as bibliotecas ficam em `target/` e `target/lib/`
  (para executar sem empacotar: `java --enable-native-access=ALL-UNNAMED -jar target/ipbox-model-converter-2.0.0.jar`).

Estrutura:

| Pacote / pasta | Conteúdo |
|---|---|
| `core` | regras de conversão e leitura/escrita de CSV (sem dependência de interface) |
| `ui` | janela principal, temas, ícones, notificações |
| `app` | preferências, log, caminhos de dados |
| `src/main/resources/.../icons` | ícones SVG (coloridos de acordo com o tema) |
| `src/main/resources/.../themes` | ajustes visuais do FlatLaf para os temas claro e escuro |
| `packaging/windows` | ícone `.ico` do executável |
| `tools/IconGenerator.java` | gera o ícone do aplicativo (`java tools/IconGenerator.java`) |

Os testes incluem `LegacyParityTest`, que compara byte a byte a saída da versão 2 com a da versão 1.0
(código original preservado em `src/test/java/.../legacy`) para centenas de arquivos gerados aleatoriamente.
