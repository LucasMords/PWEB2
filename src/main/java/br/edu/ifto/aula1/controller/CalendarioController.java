package br.edu.ifto.aula1.controller;

import br.edu.ifto.aula1.model.entity.Medico;
import br.edu.ifto.aula1.model.entity.Paciente;
import br.edu.ifto.aula1.model.entity.Perfil;
import br.edu.ifto.aula1.security.Papeis;
import br.edu.ifto.aula1.service.CalendarioService;
import br.edu.ifto.aula1.service.MedicoService;
import br.edu.ifto.aula1.service.PacienteService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Clock;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Calendário mensal de consultas, com o conteúdo conforme o perfil:
 * - administração e atendimento: os horários ocupados de todos os médicos, com filtro por médico;
 * - médico: só a própria agenda (o médico informado na URL é ignorado);
 * - paciente: só os próprios agendamentos.
 * Médico e paciente vêm sempre da conta autenticada.
 */
@Controller
public class CalendarioController {

    // Só o formato AAAA-MM e anos de 1900 a 2999: anos com mais dígitos, com sinal ou muito
    // distantes, que o YearMonth aceita, levariam a grade para fora de qualquer agenda real.
    private static final Pattern FORMATO_MES = Pattern.compile("(19|2\\d)\\d{2}-\\d{2}");

    private static final DateTimeFormatter MES_POR_EXTENSO =
            DateTimeFormatter.ofPattern("MMMM 'de' yyyy", Locale.of("pt", "BR"));

    private final CalendarioService service;
    private final MedicoService medicoService;
    private final PacienteService pacienteService;
    private final Clock clock;

    public CalendarioController(CalendarioService service, MedicoService medicoService,
                                PacienteService pacienteService, Clock clock) {
        this.service = service;
        this.medicoService = medicoService;
        this.pacienteService = pacienteService;
        this.clock = clock;
    }

    /** Mês ausente ou inválido mostra o mês atual; médico inválido é tratado como "todos". */
    @GetMapping("/calendario")
    public String mes(@RequestParam(name = "mes", required = false) String mesInformado,
                      @RequestParam(name = "medicoId", required = false) String medicoInformado,
                      Authentication autenticacao, Model model) {
        YearMonth mes = lerMes(mesInformado).orElse(YearMonth.now(clock));

        if (Papeis.daAdministracao(autenticacao)) {
            Long medicoId = lerId(medicoInformado);
            model.addAttribute("calendario", service.montar(mes, medicoId));
            model.addAttribute("medicoId", medicoId);
            model.addAttribute("medicos", medicoService.listar());
            model.addAttribute("equipe", true);
        } else if (Papeis.temAlgum(autenticacao, Perfil.MEDICO)) {
            Medico medico = medicoService.buscarPorLogin(autenticacao.getName())
                    .orElseThrow(() -> new AccessDeniedException("Conta sem médico vinculado."));
            model.addAttribute("calendario", service.montar(mes, medico.getId()));
            model.addAttribute("equipe", true);
        } else {
            Paciente paciente = pacienteService.buscarPorLogin(autenticacao.getName())
                    .orElseThrow(() -> new AccessDeniedException("Conta sem paciente vinculado."));
            model.addAttribute("calendario", service.montarDoPaciente(mes, paciente.getId()));
            model.addAttribute("equipe", false);
        }

        String extenso = mes.format(MES_POR_EXTENSO);
        model.addAttribute("mesPorExtenso", Character.toUpperCase(extenso.charAt(0)) + extenso.substring(1));
        model.addAttribute("mesAtual", YearMonth.now(clock));
        return "calendario/mes";
    }

    private static Optional<YearMonth> lerMes(String texto) {
        if (texto == null || !FORMATO_MES.matcher(texto).matches())
            return Optional.empty();
        try {
            return Optional.of(YearMonth.parse(texto));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private static Long lerId(String texto) {
        try {
            return texto == null || texto.isBlank() ? null : Long.valueOf(texto);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
