package edu.campus.complaints.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.view.RedirectView;

/** Keeps short links to sign-in and portal home pages working. */
@Controller
public class SignInPageController {

    @GetMapping({"/{page:student-login|admin-login|department-login|register}",
            "/{page:student-login|admin-login|department-login|register}/"})
    RedirectView accountPage(@PathVariable String page) {
        return redirect("/" + page + ".html");
    }

    @GetMapping({"/{portal:student|admin|department}", "/{portal:student|admin|department}/",
            "/{portal:student|admin|department}/dashboard", "/{portal:student|admin|department}/dashboard/"})
    RedirectView dashboard(@PathVariable String portal) {
        return redirect("/" + portal + "/dashboard.html");
    }

    private static RedirectView redirect(String path) {
        var redirect = new RedirectView(path, true);
        redirect.setPropagateQueryParams(true);
        return redirect;
    }
}
