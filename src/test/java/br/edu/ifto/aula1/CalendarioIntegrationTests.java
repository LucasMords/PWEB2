package br.edu.ifto.aula1;

import br.edu.ifto.aula1.model.entity.Agenda;
import br.edu.ifto.aula1.model.entity.Agendamento;
import br.edu.ifto.aula1.model.entity.Medico;
import br.edu.ifto.aula1.model.entity.Paciente;
import br.edu.ifto.aula1.model.repository.AgendaRepository;
import br.edu.ifto.aula1.model.repository.AgendamentoRepository;
import br.edu.ifto.aula1.model.repository.MedicoRepository;
import br.edu.ifto.aula1.model.repository.PacienteRepository;
import br.edu.ifto.aula1.service.CalendarioService.CalendarioMes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Calendário mensal (/calendario): quem acessa e o que cada perfil vê. Usa os atendimentos
 * do V1_1 de setembro de 2026 (datas fixas): Ana com a Dra. Beatriz em 03/09, às 14h30, e
 * Carlos com o Dr. Eduardo em 05/09, às 10h, ambos realizados e com observações gravadas, e
 * a falta de Carlos com a Dra. Beatriz em 10/09, às 8h.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CalendarioIntegrationTests {

    private static final String SETEMBRO = "2026-09";
    private static final String CONSULTA_DO_EDUARDO = "title=\"10:00 · Carlos Lima · Realizado\"";
    private static final String FALTA_COM_A_BEATRIZ = "title=\"08:00 · Carlos Lima · Faltou\"";

    @Autowired private MockMvc mvc;
    @Autowired private Clock clock;
    @Autowired private MedicoRepository medicos;
    @Autowired private PacienteRepository pacientes;
    @Autowired private AgendaRepository agendas;
    @Autowired private AgendamentoRepository agendamentos;

    private final RequestPostProcessor atendente = user("atendente").roles("ATENDENTE");
    private final RequestPostProcessor admin = user("admin").roles("ADMIN", "ATENDENTE");
    private final RequestPostProcessor contaDaAna = httpBasic("ana.souza", "Paciente123");
    private final RequestPostProcessor contaDaBeatriz = httpBasic("beatriz.rocha", "Medico123");

    @Test
    void anonimoEhLevadoAoLogin() throws Exception {
        mvc.perform(get("/calendario").accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void todosOsPerfisAbremOCalendario() throws Exception {
        for (RequestPostProcessor conta : List.of(atendente, admin, contaDaAna, contaDaBeatriz))
            assertThat(html(get("/calendario").with(conta))).contains("<title>Calendário · Clínica IFTO</title>");
    }

    @Test
    void contaSemPerfilNaoAbreOCalendario() throws Exception {
        mvc.perform(get("/calendario").with(user("sem.perfil").roles("OUTRO")))
                .andExpect(status().isForbidden());
    }

    @Test
    void contaDeMedicoSemMedicoVinculadoRecebe403() throws Exception {
        // Conta só com o perfil MEDICO, sem cadastro de médico: não há agenda própria para mostrar.
        mvc.perform(get("/calendario").with(user("medico.sem.vinculo").roles("MEDICO")))
                .andExpect(status().isForbidden());
    }

    @Test
    void contaComAdminEMedicoVeComoEquipe() throws Exception {
        Medico beatriz = medicos.findByUsuarioLogin("beatriz.rocha").orElseThrow();
        Medico eduardo = medicos.findByUsuarioLogin("eduardo.melo").orElseThrow();

        MvcResult resultado = abrir(get("/calendario").param("mes", SETEMBRO)
                .with(user("admin.medico").roles("ADMIN", "MEDICO")));
        String html = resultado.getResponse().getContentAsString();

        assertThat(html).contains("name=\"medicoId\"", "· Ana Souza", CONSULTA_DO_EDUARDO, FALTA_COM_A_BEATRIZ);
        assertThat(agendamentosDo(resultado)).extracting(ag -> ag.getAgenda().getMedico().getId())
                .contains(beatriz.getId(), eduardo.getId());
    }

    @Test
    void pacienteSoVeOsProprios() throws Exception {
        Paciente ana = pacientes.findByUsuarioLogin("ana.souza").orElseThrow();

        MvcResult resultado = abrir(get("/calendario").param("mes", SETEMBRO).with(contaDaAna));
        String html = resultado.getResponse().getContentAsString();

        assertThat(agendamentosDo(resultado)).isNotEmpty()
                .allSatisfy(ag -> assertThat(ag.getPaciente().getId()).isEqualTo(ana.getId()));
        assertThat(html).contains("14:30", "· Dra. Beatriz Rocha (Cardiologia)", "datetime=\"2026-09-03T14:30\"");
        // A consulta do Carlos com o Dr. Eduardo, no mesmo mês, não aparece; nem o filtro de médicos.
        assertThat(html).doesNotContain("Dr. Eduardo Melo", "Carlos Lima", "name=\"medicoId\"");
        // O paciente não tem acesso à agenda do dia.
        assertThat(html).doesNotContain("href=\"/agenda/dia");
    }

    @Test
    void pacienteNaoUsaOMedicoIdParaVerOutrosPacientes() throws Exception {
        Medico eduardo = medicos.findByUsuarioLogin("eduardo.melo").orElseThrow();

        String html = html(get("/calendario").param("mes", SETEMBRO)
                .param("medicoId", eduardo.getId().toString()).with(contaDaAna));

        assertThat(html).contains("· Dra. Beatriz Rocha (Cardiologia)");
        assertThat(html).doesNotContain("Carlos Lima", "Dr. Eduardo Melo");
    }

    @Test
    void medicoNaoVeOutroMedicoMesmoComMedicoId() throws Exception {
        Medico beatriz = medicos.findByUsuarioLogin("beatriz.rocha").orElseThrow();
        Medico eduardo = medicos.findByUsuarioLogin("eduardo.melo").orElseThrow();

        MvcResult resultado = abrir(get("/calendario").param("mes", SETEMBRO)
                .param("medicoId", eduardo.getId().toString()).with(contaDaBeatriz));
        String html = resultado.getResponse().getContentAsString();

        assertThat(agendamentosDo(resultado)).isNotEmpty()
                .allSatisfy(ag -> assertThat(ag.getAgenda().getMedico().getId()).isEqualTo(beatriz.getId()));
        assertThat(html).contains("14:30", "· Ana Souza");
        assertThat(html).contains(FALTA_COM_A_BEATRIZ, "calendario-item-faltou");
        assertThat(html).doesNotContain(CONSULTA_DO_EDUARDO, "name=\"medicoId\"");
        // O dia leva à agenda do dia.
        assertThat(html).contains("href=\"/agenda/dia?data=2026-09-03");
    }

    @Test
    void atendenteVeTodosOsMedicosEFiltraPorUm() throws Exception {
        Medico beatriz = medicos.findByUsuarioLogin("beatriz.rocha").orElseThrow();

        String todos = html(get("/calendario").param("mes", SETEMBRO).with(atendente));
        assertThat(todos).contains("· Ana Souza", CONSULTA_DO_EDUARDO, FALTA_COM_A_BEATRIZ, "name=\"medicoId\"");

        MvcResult resultado = abrir(get("/calendario").param("mes", SETEMBRO)
                .param("medicoId", beatriz.getId().toString()).with(atendente));
        String filtrado = resultado.getResponse().getContentAsString();

        assertThat(agendamentosDo(resultado)).isNotEmpty()
                .allSatisfy(ag -> assertThat(ag.getAgenda().getMedico().getId()).isEqualTo(beatriz.getId()));
        assertThat(filtrado).contains("· Ana Souza", FALTA_COM_A_BEATRIZ);
        assertThat(filtrado).doesNotContain(CONSULTA_DO_EDUARDO);
        assertThat(filtrado).contains("href=\"/agenda/dia?data=2026-09-03&amp;medicoId=" + beatriz.getId() + "\"");
    }

    @Test
    void medicoIdInvalidoMostraTodosOsMedicos() throws Exception {
        String html = html(get("/calendario").param("mes", SETEMBRO).param("medicoId", "abc").with(atendente));

        assertThat(html).contains("· Ana Souza", CONSULTA_DO_EDUARDO);
    }

    @Test
    void mesAusenteOuInvalidoMostraOMesAtual() throws Exception {
        YearMonth atual = YearMonth.now(clock);
        for (String mes : new String[] {null, "", "abc", "2026-13", "2026-9", "+12026-01", "2026-09-03", "0000-05", "1899-12", "3000-01"}) {
            MockHttpServletRequestBuilder requisicao = get("/calendario").with(atendente);
            if (mes != null)
                requisicao.param("mes", mes);

            assertThat(calendarioDo(abrir(requisicao)).mes()).as("mes=%s", mes).isEqualTo(atual);
        }
    }

    @Test
    void observacoesDasConsultasNaoAparecem() throws Exception {
        for (RequestPostProcessor conta : List.of(atendente, contaDaAna, contaDaBeatriz)) {
            String html = html(get("/calendario").param("mes", SETEMBRO).with(conta));
            assertThat(html).doesNotContain("Retorno para avaliacao de exames.", "Primeira consulta.");
        }
    }

    @Test
    void canceladosNaoAparecem() throws Exception {
        Medico beatriz = medicos.findByUsuarioLogin("beatriz.rocha").orElseThrow();
        Paciente ana = pacientes.findByUsuarioLogin("ana.souza").orElseThrow();
        Paciente carlos = pacientes.findByUsuarioLogin("carlos.lima").orElseThrow();
        // Mês distante, que nenhum outro teste usa.
        LocalDate data = LocalDate.now(clock).plusYears(15).withDayOfMonth(10);
        LocalDateTime agora = LocalDateTime.now(clock);

        agendamentos.save(new Agendamento(agendas.save(new Agenda(beatriz, data, LocalTime.of(8, 0))), ana, agora));
        Agendamento cancelado = new Agendamento(agendas.save(new Agenda(beatriz, data, LocalTime.of(9, 0))), carlos, agora);
        cancelado.cancelar(agora, "atendente", null);
        agendamentos.save(cancelado);

        MvcResult resultado = abrir(get("/calendario").param("mes", YearMonth.from(data).toString())
                .param("medicoId", beatriz.getId().toString()).with(atendente));

        assertThat(agendamentosDo(resultado)).singleElement()
                .satisfies(ag -> assertThat(ag.getPaciente().getId()).isEqualTo(ana.getId()));
        assertThat(resultado.getResponse().getContentAsString()).contains("08:00", "· Ana Souza")
                .doesNotContain("Carlos Lima", "09:00");
    }

    @Test
    void barraLateralTemOLinkDoCalendarioMarcadoComoAtual() throws Exception {
        String html = html(get("/calendario").with(contaDaAna));

        assertThat(html).containsPattern("<a[^>]*class=\"nav-link active\"[^>]*href=\"/calendario\"[^>]*aria-current=\"page\"");
        assertThat(html(get("/").with(atendente))).contains("href=\"/calendario\"");
    }

    // ---------- Apoio ----------

    private MvcResult abrir(MockHttpServletRequestBuilder requisicao) throws Exception {
        return mvc.perform(requisicao).andExpect(status().isOk()).andReturn();
    }

    private String html(MockHttpServletRequestBuilder requisicao) throws Exception {
        return abrir(requisicao).getResponse().getContentAsString();
    }

    private static CalendarioMes calendarioDo(MvcResult resultado) {
        return (CalendarioMes) resultado.getModelAndView().getModel().get("calendario");
    }

    private static List<Agendamento> agendamentosDo(MvcResult resultado) {
        return calendarioDo(resultado).semanas().stream()
                .flatMap(semana -> semana.dias().stream())
                .flatMap(dia -> dia.agendamentos().stream())
                .toList();
    }
}
