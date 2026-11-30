package br.edu.ifto.aula1.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Informa às telas qual página está aberta, para a barra lateral destacar o link atual.
 * O Thymeleaf 3.1 não expõe mais o {@code #request} aos templates, por isso o caminho
 * vai pelo model.
 */
@ControllerAdvice
public class NavegacaoAdvice {

    @ModelAttribute("caminhoAtual")
    public String caminhoAtual(HttpServletRequest request) {
        // Sem o context path, para o template comparar com os caminhos das rotas.
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
