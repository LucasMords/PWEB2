package br.edu.ifto.aula1.service;

import br.edu.ifto.aula1.model.entity.Agenda;
import br.edu.ifto.aula1.model.entity.Agendamento;
import br.edu.ifto.aula1.model.entity.Medico;
import br.edu.ifto.aula1.model.entity.Paciente;
import br.edu.ifto.aula1.model.entity.StatusAgendamento;
import br.edu.ifto.aula1.model.repository.AgendamentoRepository;
import br.edu.ifto.aula1.service.CalendarioService.CalendarioMes;
import br.edu.ifto.aula1.service.CalendarioService.Dia;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Montagem da grade do calendário mensal, com o repositório simulado e o relógio fixo. */
@ExtendWith(MockitoExtension.class)
class CalendarioServiceTest {

    private static final ZoneId FUSO = ZoneId.systemDefault();
    // "Agora" dos testes: quinta-feira, 10/01/2030, 10h. Janeiro de 2030 começa numa terça-feira
    // e termina numa quinta: a grade vai de domingo, 30/12/2029, a sábado, 02/02/2030.
    private static final LocalDateTime AGORA = LocalDateTime.of(2030, 1, 10, 10, 0);
    private static final YearMonth JANEIRO = YearMonth.of(2030, 1);
    private static final LocalDate INICIO_DA_GRADE = LocalDate.of(2029, 12, 30);
    private static final LocalDate FIM_DA_GRADE = LocalDate.of(2030, 2, 2);

    @Mock private AgendamentoRepository repository;
    private CalendarioService service;

    @BeforeEach
    void preparar() {
        service = new CalendarioService(repository, Clock.fixed(AGORA.atZone(FUSO).toInstant(), FUSO));
    }

    @Test
    void gradeComecaNoDomingoTerminaNoSabadoECobreOMesInteiro() {
        CalendarioMes calendario = montarJaneiro(List.of());

        List<Dia> dias = todosOsDias(calendario);
        assertThat(calendario.semanas()).hasSize(5).allSatisfy(semana -> assertThat(semana.dias()).hasSize(7));
        assertThat(dias.getFirst().data()).isEqualTo(INICIO_DA_GRADE);
        assertThat(dias.getFirst().data().getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
        assertThat(dias.getLast().data()).isEqualTo(FIM_DA_GRADE);
        assertThat(dias.getLast().data().getDayOfWeek()).isEqualTo(DayOfWeek.SATURDAY);
        assertThat(dias.stream().filter(Dia::doMes)).hasSize(31);
        // Os dias seguem em sequência, sem pular nenhum.
        for (int i = 1; i < dias.size(); i++)
            assertThat(dias.get(i).data()).isEqualTo(dias.get(i - 1).data().plusDays(1));
    }

    @Test
    void mesQueComecaNoDomingoNaoTemDiasDoMesAnterior() {
        // Setembro de 2030 começa num domingo e termina numa segunda.
        when(repository.buscarAtivosNoPeriodo(any(), any(), isNull(), eq(StatusAgendamento.CANCELADO)))
                .thenReturn(List.of());

        CalendarioMes calendario = service.montar(YearMonth.of(2030, 9), null);

        Dia primeiro = todosOsDias(calendario).getFirst();
        assertThat(primeiro.data()).isEqualTo(LocalDate.of(2030, 9, 1));
        assertThat(primeiro.doMes()).isTrue();
        verify(repository).buscarAtivosNoPeriodo(LocalDate.of(2030, 9, 1), LocalDate.of(2030, 10, 5),
                null, StatusAgendamento.CANCELADO);
    }

    @Test
    void marcaOsDiasDeForaDoMes() {
        List<Dia> dias = todosOsDias(montarJaneiro(List.of()));

        assertThat(dia(dias, INICIO_DA_GRADE).doMes()).isFalse();
        assertThat(dia(dias, LocalDate.of(2029, 12, 31)).doMes()).isFalse();
        assertThat(dia(dias, LocalDate.of(2030, 1, 1)).doMes()).isTrue();
        assertThat(dia(dias, LocalDate.of(2030, 1, 31)).doMes()).isTrue();
        assertThat(dia(dias, LocalDate.of(2030, 2, 1)).doMes()).isFalse();
    }

    @Test
    void destacaSoODiaDeHojePeloRelogio() {
        List<Dia> dias = todosOsDias(montarJaneiro(List.of()));

        assertThat(dias.stream().filter(Dia::hoje).map(Dia::data)).containsExactly(LocalDate.of(2030, 1, 10));
    }

    @Test
    void outroMesNaoTemDiaDeHoje() {
        when(repository.buscarAtivosNoPeriodo(any(), any(), isNull(), any())).thenReturn(List.of());

        CalendarioMes calendario = service.montar(YearMonth.of(2030, 3), null);

        assertThat(todosOsDias(calendario)).noneMatch(Dia::hoje);
    }

    @Test
    void agrupaOsAgendamentosPorDiaNaOrdemDaConsulta() {
        Agendamento oito = agendamento(LocalDate.of(2030, 1, 15), LocalTime.of(8, 0), StatusAgendamento.REALIZADO);
        Agendamento nove = agendamento(LocalDate.of(2030, 1, 15), LocalTime.of(9, 0), StatusAgendamento.AGENDADO);
        Agendamento foraDoMes = agendamento(LocalDate.of(2030, 2, 1), LocalTime.of(10, 0), StatusAgendamento.FALTOU);

        List<Dia> dias = todosOsDias(montarJaneiro(List.of(oito, nove, foraDoMes)));

        assertThat(dia(dias, LocalDate.of(2030, 1, 15)).agendamentos()).containsExactly(oito, nove);
        // Os dias de fora do mês também mostram as consultas: a grade é consultada inteira.
        assertThat(dia(dias, LocalDate.of(2030, 2, 1)).agendamentos()).containsExactly(foraDoMes);
        assertThat(dia(dias, LocalDate.of(2030, 1, 16)).isVazio()).isTrue();
    }

    @Test
    void mostraAteTresPorDiaEContaOsExcedentes() {
        LocalDate data = LocalDate.of(2030, 1, 20);
        List<Agendamento> cinco = List.of(
                agendamento(data, LocalTime.of(8, 0), StatusAgendamento.AGENDADO),
                agendamento(data, LocalTime.of(9, 0), StatusAgendamento.AGENDADO),
                agendamento(data, LocalTime.of(10, 0), StatusAgendamento.AGENDADO),
                agendamento(data, LocalTime.of(11, 0), StatusAgendamento.AGENDADO),
                agendamento(data, LocalTime.of(12, 0), StatusAgendamento.AGENDADO));

        Dia dia = dia(todosOsDias(montarJaneiro(cinco)), data);

        assertThat(dia.getVisiveis()).containsExactlyElementsOf(cinco.subList(0, 3));
        assertThat(dia.getExcedentes()).isEqualTo(2);
    }

    @Test
    void mesSemAgendamentosFicaVazio() {
        CalendarioMes calendario = montarJaneiro(List.of());

        assertThat(calendario.isVazio()).isTrue();
        assertThat(todosOsDias(calendario)).allSatisfy(dia -> {
            assertThat(dia.isVazio()).isTrue();
            assertThat(dia.getExcedentes()).isZero();
        });
    }

    @Test
    void filtraPeloMedicoInformadoSemOsCancelados() {
        when(repository.buscarAtivosNoPeriodo(INICIO_DA_GRADE, FIM_DA_GRADE, 7L, StatusAgendamento.CANCELADO))
                .thenReturn(List.of(agendamento(LocalDate.of(2030, 1, 10), LocalTime.of(14, 0), StatusAgendamento.AGENDADO)));

        CalendarioMes calendario = service.montar(JANEIRO, 7L);

        assertThat(calendario.isVazio()).isFalse();
        verify(repository, never()).buscarAtivosDoPacienteNoPeriodo(anyLong(), any(), any(), any());
    }

    @Test
    void calendarioDoPacienteConsultaSoOsAgendamentosDele() {
        Agendamento meu = agendamento(LocalDate.of(2030, 1, 22), LocalTime.of(9, 30), StatusAgendamento.AGENDADO);
        when(repository.buscarAtivosDoPacienteNoPeriodo(3L, INICIO_DA_GRADE, FIM_DA_GRADE, StatusAgendamento.CANCELADO))
                .thenReturn(List.of(meu));

        CalendarioMes calendario = service.montarDoPaciente(JANEIRO, 3L);

        assertThat(dia(todosOsDias(calendario), LocalDate.of(2030, 1, 22)).agendamentos()).containsExactly(meu);
        verify(repository, never()).buscarAtivosNoPeriodo(any(), any(), any(), any());
    }

    @Test
    void navegaParaOMesAnteriorEOProximo() {
        CalendarioMes calendario = montarJaneiro(List.of());

        assertThat(calendario.getAnterior()).isEqualTo(YearMonth.of(2029, 12));
        assertThat(calendario.getProximo()).isEqualTo(YearMonth.of(2030, 2));
    }

    // ---------- Apoio ----------

    private CalendarioMes montarJaneiro(List<Agendamento> agendamentos) {
        when(repository.buscarAtivosNoPeriodo(INICIO_DA_GRADE, FIM_DA_GRADE, null, StatusAgendamento.CANCELADO))
                .thenReturn(agendamentos);
        return service.montar(JANEIRO, null);
    }

    private static List<Dia> todosOsDias(CalendarioMes calendario) {
        return calendario.semanas().stream().flatMap(semana -> semana.dias().stream()).toList();
    }

    private static Dia dia(List<Dia> dias, LocalDate data) {
        return dias.stream().filter(dia -> dia.data().equals(data)).findFirst().orElseThrow();
    }

    private static Agendamento agendamento(LocalDate data, LocalTime horario, StatusAgendamento status) {
        Medico medico = new Medico();
        medico.setNome("Dra. Teste");
        Agendamento agendamento = new Agendamento(new Agenda(medico, data, horario), new Paciente(), AGORA);
        if (status == StatusAgendamento.REALIZADO)
            agendamento.marcarRealizado();
        else if (status == StatusAgendamento.FALTOU)
            agendamento.marcarFalta();
        return agendamento;
    }
}
