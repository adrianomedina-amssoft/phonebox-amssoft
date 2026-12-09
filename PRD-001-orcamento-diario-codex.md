# Consumo diário e orçamento do Codex no PhoneBox

Adicionar à página AI quotas um gráfico do uso diário da cota semanal, referência de 15%, orçamento de hoje e ritmo disponível até a renovação. A meta do ciclo é 99%, com aviso visual aos 80% do orçamento diário e ao exceder. Usar a hora real da renovação e ponderar dias parciais pelas horas disponíveis em Manaus.

Coletar a cada minuto pelo Agendador do Windows a leitura ao vivo já oferecida pelo PhoneBox. Persistir somente percentual, horário e renovação no perfil do Windows. Exigir leituras em até seis minutos de ambos os lados da meia-noite para atribuir consumo integral a um dia. Identificar lacunas e estimativas. Exibir o widget ao lado do nativo em paisagem e abaixo em retrato. Manter APK, pareamento e firewall.

Validar caso 52% → 61% com quatro dias completos (9% usados, 2,7% disponíveis), ultrapassagem do orçamento, renovação parcial, lacunas e fonte desatualizada. Confirmar publicação, tarefa e renderização. Para reverter, remover a tarefa PhoneBox-Codex-Daily e o widget codex-daily-budget, restaurar as dimensões do cartão original e desligar a consulta ao vivo se estava desligada antes. O backup do trecho alterado fica no perfil do Windows.

## Correções da revisão

1. Separar trechos de medição a cada queda no percentual acumulado. Preservar dias fechados dentro de um trecho e mostrar como parcial o dia que cruza a queda.
2. Se houver leituras próximas dos dois lados de uma renovação confirmada, iniciar o novo ciclo em 0% no horário da virada. Distribuir o orçamento do primeiro dia pelas horas que sobram até a meia-noite. Manter o estado parcial se a transição não tiver sido observada.
3. Publicar o vencimento do orçamento diário calculado pelo coletor no fuso de Manaus. No celular, invalidar o valor nesse horário mesmo sem uma nova publicação.

Executar os testes de regressão com datas simuladas, validar o painel em paisagem e retrato e conferir a tarefa e a publicação com a cota real. Atualizar somente o conteúdo do widget instalado.

## Recuperação de histórico

Importar uma vez as medições semanais dos registros locais do Codex para o ciclo confirmado pela fonte ao vivo. Aceitar apenas leituras anteriores à primeira coleta daquele ciclo. Guardar horário, percentual e renovação em arquivo separado. Exibir valores recuperados com o asterisco de estimativa do gráfico. Preservar as medições completas e manter o orçamento diário baseado na série ao vivo. Validar os dias recuperados no painel real.

Após a revisão, preservar o maior consumo parcial observado em um único trecho contínuo do dia. Ignorar o histórico importado se estiver indisponível ou inválido e publicar a cota ao vivo normalmente. Examinar os arquivos locais independentemente da data de criação da sessão e selecionar cada evento pelo horário e pela renovação do ciclo. Testar os três cenários com dados simulados antes de reimportar as leituras reais.

## Conferência das barras com o total semanal

Exibir o percentual acumulado da cota semanal no widget. Quando houver leitura de 0% perto do início do ciclo e leituras válidas nas viradas até a medição ao vivo de hoje, estimar cada barra pela diferença entre esses marcos acumulados. Se faltar uma virada, preservar as barras parciais e exibir o percentual ainda sem dia confirmado. O histórico continua restrito à visualização e o orçamento de hoje segue sendo calculado com a coleta ao vivo.

Após a revisão, reconciliar cada dia independentemente e também nos ciclos que têm só leituras ao vivo. Se faltar a leitura de fechamento de um dia já iniciado com um marco válido, manter a última medição daquele dia como parcial. Uma lacuna posterior não altera uma barra já fechada. Validar a virada sem leitura, a retomada após a lacuna e o primeiro ciclo sem histórico importado.

## Meta visual ajustada pelo dia anterior

Acrescentar uma barra de meta diária. Partir de 15% e abater somente o que passou de 15% ontem, com piso zero. Se ontem tiver ficado abaixo de 15%, manter a referência de 15%. Com 16% ontem e 11% hoje, mostrar meta de 14%, barra preenchida em 11 de 14 e 3 pontos percentuais restantes. Usar asterisco para estimativas, suspender a folga quando o consumo de hoje estiver parcial e manter a previsão do ciclo separada. Ocultar a meta antiga à meia-noite ou quando a leitura perder validade.

Após a revisão, limitar a folga principal pelo menor valor entre a meta diária e a previsão do ciclo. Se o ciclo não tiver folga, destacar isso mesmo quando a meta diária ainda estiver abaixo do teto. Quando ontem estiver parcial, abater o excesso já medido e mostrar a meta e a folga como valores máximos, que podem cair com novas leituras. A barra mantém o progresso em relação à meta diária.

## Layout em paisagem no M7

Empilhar o cartão nativo de cotas e o widget de orçamento na página AI quotas, cada um usando toda a largura e metade da altura. No widget inferior, usar a largura disponível para colocar meta e previsão ao lado do gráfico e do total semanal. Manter o layout em retrato e as demais páginas. Validar os dois cartões e a legibilidade do histórico no navegador antes de conferir no M7.

Aplicar ao widget de consumo diário a superfície e a borda do cartão nativo do PhoneBox. Usar a tipografia, os tons de texto, os divisores e as cores de destaque dos demais cartões. Manter a meta como informação principal, seguida pela previsão do ciclo, sem alterar os cálculos.
