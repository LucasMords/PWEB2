package br.edu.ifto.aula1;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Barra lateral do fragmento navbar: grupos por perfil, link ativo e páginas sem login. */
@SpringBootTest
@AutoConfigureMockMvc
class NavegacaoIntegrationTests {

    private static final String ATIVO = "aria-current=\"page\"";

    private final RequestPostProcessor admin = user("admin").roles("ADMIN", "ATENDENTE");
    private final RequestPostProcessor atendente = user("atendente").roles("ATENDENTE");

    @Autowired private MockMvc mvc;

    private String html(MockHttpServletRequestBuilder requisicao, int status) throws Exception {
        return mvc.perform(requisicao).andExpect(status().is(status))
                .andReturn().getResponse().getContentAsString();
    }

    /** O link com o href informado está marcado como a página atual. */
    private static String padraoLinkAtivo(String href) {
        return "<a[^>]*class=\"nav-link active\"[^>]*href=\"" + href + "\"[^>]*" + ATIVO;
    }

    @Test
    void pacienteVeSoAMinhaAreaSemOsGruposDaEquipeNemDaAdministracao() throws Exception {
        String html = html(get("/").with(httpBasic("ana.souza", "Paciente123")), 200);

        assertThat(html).contains(">Minha área<", "href=\"/usuario/agendamentos\"",
                "href=\"/usuario/consultas\"", "href=\"/usuario/dados\"");
        assertThat(html).doesNotContain(">Agenda<", ">Atendimento<", ">Cadastros<", ">Administração<",
                "href=\"/pacientes/list\"", "href=\"/medicos/list\"", "href=\"/contas/list\"",
                "href=\"/auditoria\"");
    }

    @Test
    void adminVeOsGruposDaEquipeEDaAdministracao() throws Exception {
        String html = html(get("/").with(admin), 200);

        assertThat(html).contains(">Agenda<", ">Atendimento<", ">Cadastros<", ">Administração<",
                "href=\"/contas/list\"", "href=\"/auditoria\"", "href=\"/pacientes/list\"");
        // Meus agendamentos e Minhas consultas são do paciente e do médico; Meus dados é de todos.
        assertThat(html).contains(">Minha área<", "href=\"/usuario/dados\"");
        assertThat(html).doesNotContain("href=\"/usuario/agendamentos\"", "href=\"/usuario/consultas\"");
    }

    @Test
    void medicoVeOsGruposDaEquipeEAMinhaAreaMasNaoAAdministracao() throws Exception {
        String html = html(get("/").with(httpBasic("beatriz.rocha", "Medico123")), 200);

        assertThat(html).contains(">Agenda<", ">Atendimento<", ">Cadastros<", ">Minha área<",
                "href=\"/agenda/dia\"", "href=\"/pacientes/list\"",
                "href=\"/usuario/agendamentos\"", "href=\"/usuario/consultas\"", "href=\"/usuario/dados\"");
        assertThat(html).doesNotContain(">Administração<", "href=\"/contas/list\"", "href=\"/auditoria\"");
    }

    @Test
    void anonimoNaoRecebeOBotaoDoMenuEOLogadoRecebe() throws Exception {
        // aria-controls só existe no botão que abre o menu (o de fechar fica dentro da barra).
        String botaoDoMenu = "aria-controls=\"menuLateral\"";
        assertThat(html(get("/privacidade"), 200)).doesNotContain(botaoDoMenu);
        assertThat(html(get("/privacidade").with(atendente), 200)).contains(botaoDoMenu);
    }

    @Test
    void atendenteNaoVeAAdministracao() throws Exception {
        String html = html(get("/").with(atendente), 200);

        assertThat(html).contains(">Cadastros<");
        assertThat(html).doesNotContain(">Administração<", "href=\"/contas/list\"", "href=\"/auditoria\"");
    }

    @Test
    void marcaComoAtualSoOLinkDaPaginaAberta() throws Exception {
        String pacientes = html(get("/pacientes/list").with(atendente), 200);
        assertThat(pacientes).containsPattern(padraoLinkAtivo("/pacientes/list"));
        assertThat(pacientes.split(ATIVO, -1)).hasSize(2);

        // /agendamentos começa com "/agenda", mas não pode acender o link dos horários.
        String agendamentos = html(get("/agendamentos/list").with(atendente), 200);
        assertThat(agendamentos).containsPattern(padraoLinkAtivo("/agendamentos/list"));
        assertThat(agendamentos.split(ATIVO, -1)).hasSize(2);

        String inicio = html(get("/").with(atendente), 200);
        assertThat(inicio).containsPattern(padraoLinkAtivo("/"));
        assertThat(inicio.split(ATIVO, -1)).hasSize(2);
    }

    @Test
    void cadastroDeHorariosMantemOLinkDosHorariosAtivo() throws Exception {
        String html = html(get("/agenda/form").with(user("beatriz.rocha").roles("MEDICO")), 200);

        assertThat(html).containsPattern(padraoLinkAtivo("/agenda/list"));
        assertThat(html).doesNotContainPattern(padraoLinkAtivo("/agenda/dia"));
    }

    @Test
    void anonimoVeAMarcaEOBotaoEntrarNaPaginaDePrivacidade() throws Exception {
        String html = html(get("/privacidade"), 200);

        assertThat(html).contains("Clínica IFTO", "href=\"/login\"");
        assertThat(html).doesNotContain("Sair", ">Minha área<", ">Início<", "href=\"/logout\"");
    }

    @Test
    void paginaDeErroRenderizaANavegacaoParaAnonimo() throws Exception {
        String html = html(get("/error").accept(MediaType.TEXT_HTML)
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/nao-existe"), 404);

        assertThat(html).contains("Registro não encontrado", "layout-navegacao", "href=\"/login\"");
        assertThat(html).doesNotContain(ATIVO);
    }

    @Test
    void carregaOJavaScriptDoBootstrapUmaVezNoHeadComDefer() throws Exception {
        // A lista de agendamentos também inclui o fragmento "scripts" (modais de confirmação).
        String html = html(get("/agendamentos/list").with(atendente), 200);

        String head = html.substring(0, html.indexOf("</head>"));
        assertThat(head).containsPattern("<script defer src=\"[^\"]*bootstrap\\.bundle\\.min\\.js\"");
        assertThat(html.split("bootstrap\\.bundle\\.min\\.js", -1)).hasSize(2);
        assertThat(html).contains("<script defer src=\"/js/confirmacao.js\"");
    }
}
