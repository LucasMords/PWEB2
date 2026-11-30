package br.edu.ifto.aula1.service;

import br.edu.ifto.aula1.model.entity.Agendamento;
import br.edu.ifto.aula1.model.entity.StatusAgendamento;
import br.edu.ifto.aula1.model.repository.AgendamentoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Calendário mensal de consultas: a grade do mês em semanas completas (de domingo a sábado),
 * com os agendamentos de cada dia. Os cancelados não aparecem, porque não ocupam o horário.
 * Uma só consulta ao banco por mês, qualquer que seja o número de agendamentos.
 */
@Service
@Transactional(readOnly = true)
public class CalendarioService {

    /** Quantos agendamentos cada dia mostra na grade; os demais viram "+N". */
    public static final int ITENS_POR_DIA = 3;

    private final AgendamentoRepository agendamentoRepository;
    private final Clock clock;

    public CalendarioService(AgendamentoRepository agendamentoRepository, Clock clock) {
        this.agendamentoRepository = agendamentoRepository;
        this.clock = clock;
    }

    /** Um dia da grade. "doMes" é falso nos dias do mês anterior ou seguinte que completam as semanas. */
    public record Dia(LocalDate data, boolean doMes, boolean hoje, List<Agendamento> agendamentos) {

        public boolean isVazio() {
            return agendamentos.isEmpty();
        }

        /** Os primeiros agendamentos do dia, que cabem na célula. */
        public List<Agendamento> getVisiveis() {
            return agendamentos.subList(0, Math.min(ITENS_POR_DIA, agendamentos.size()));
        }

        /** Quantos agendamentos ficam de fora da célula (o "+N"). */
        public int getExcedentes() {
            return Math.max(0, agendamentos.size() - ITENS_POR_DIA);
        }
    }

    public record Semana(List<Dia> dias) {
    }

    public record CalendarioMes(YearMonth mes, List<Semana> semanas) {

        public YearMonth getAnterior() {
            return mes.minusMonths(1);
        }

        public YearMonth getProximo() {
            return mes.plusMonths(1);
        }

        /** Nenhum agendamento em toda a grade. */
        public boolean isVazio() {
            return semanas.stream().flatMap(semana -> semana.dias().stream()).allMatch(Dia::isVazio);
        }
    }

    /** Equipe e médico: agendamentos de todos os médicos ("medicoId" null) ou de um só. */
    public CalendarioMes montar(YearMonth mes, Long medicoId) {
        LocalDate inicio = inicioDaGrade(mes);
        LocalDate fim = fimDaGrade(mes);
        return montar(mes, inicio, fim,
                agendamentoRepository.buscarAtivosNoPeriodo(inicio, fim, medicoId, StatusAgendamento.CANCELADO));
    }

    /** Paciente: só os próprios agendamentos. */
    public CalendarioMes montarDoPaciente(YearMonth mes, Long pacienteId) {
        LocalDate inicio = inicioDaGrade(mes);
        LocalDate fim = fimDaGrade(mes);
        return montar(mes, inicio, fim,
                agendamentoRepository.buscarAtivosDoPacienteNoPeriodo(pacienteId, inicio, fim, StatusAgendamento.CANCELADO));
    }

    static LocalDate inicioDaGrade(YearMonth mes) {
        return mes.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
    }

    static LocalDate fimDaGrade(YearMonth mes) {
        return mes.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
    }

    private CalendarioMes montar(YearMonth mes, LocalDate inicio, LocalDate fim, List<Agendamento> agendamentos) {
        // A consulta já vem ordenada por data e hora; o groupingBy mantém a ordem dentro de cada dia.
        Map<LocalDate, List<Agendamento>> porDia = agendamentos.stream()
                .collect(Collectors.groupingBy(ag -> ag.getAgenda().getData()));
        LocalDate hoje = LocalDate.now(clock);

        List<Semana> semanas = new ArrayList<>();
        for (LocalDate domingo = inicio; !domingo.isAfter(fim); domingo = domingo.plusWeeks(1)) {
            List<Dia> dias = new ArrayList<>(7);
            for (int i = 0; i < 7; i++) {
                LocalDate data = domingo.plusDays(i);
                dias.add(new Dia(data, YearMonth.from(data).equals(mes), data.equals(hoje),
                        List.copyOf(porDia.getOrDefault(data, List.of()))));
            }
            semanas.add(new Semana(List.copyOf(dias)));
        }
        return new CalendarioMes(mes, List.copyOf(semanas));
    }
}
