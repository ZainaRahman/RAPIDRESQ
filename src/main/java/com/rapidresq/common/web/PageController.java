package com.rapidresq.common.web;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PageController {

    @GetMapping({ "/", "/login", "/register", "/app", "/app/**" })
    public String renderApplication(HttpServletRequest request, Model model) {
        model.addAttribute("view", request.getRequestURI());
        return "index";
    }
}
