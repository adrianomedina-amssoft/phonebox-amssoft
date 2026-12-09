# Orçamento diário do Codex no PhoneBox

Esta personalização usa o agente e o app Android oficiais do PhoneBox 0.10.20. Adiciona à página AI quotas um gráfico semanal, uma meta diária ajustada pelo uso anterior e uma previsão até a renovação. Consulte o [PRD](PRD-001-orcamento-diario-codex.md) para ver as regras de cálculo.

## Restaurar em outro Windows

1. Instale e inicie o PhoneBox 0.10.20. Confira se a página AI quotas está ativa e exibe o Codex.
2. Clone este fork, abra a branch `codex-daily-budget` e execute `python -B install-layout.py` e `python -B collect.py` na pasta do clone. Execute com a conta do Windows que usa o PhoneBox e o Codex.
3. No Agendador de Tarefas, use o caminho absoluto de `pythonw.exe` e passe o caminho absoluto de `collect.py` como argumento, entre aspas. Execute com o usuário conectado, a cada minuto, e configure para ignorar novas instâncias enquanto uma estiver em execução.
4. Para recuperar leituras locais do ciclo atual anteriores à primeira coleta, execute `python -B import-history.py` e depois `python -B collect.py`. O widget recebe as alterações no Android já pareado.

O histórico e o backup da configuração ficam no perfil local do Windows em `%APPDATA%\PhoneBox\codex-daily-budget`. Os testes de orçamento e histórico usam a biblioteca padrão do Python. O teste do widget também usa Playwright e Chrome.
