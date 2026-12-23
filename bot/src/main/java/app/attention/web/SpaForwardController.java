package app.attention.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Forwards client-side dashboard routes to the static SPA entry point on browser refresh. */
@Controller
class SpaForwardController {

	@GetMapping({ "/servers", "/servers/{*rest}", "/inbox", "/follow-ups" })
	String forward() {
		return "forward:/index.html";
	}
}
