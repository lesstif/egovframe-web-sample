package egovframework.example.document.web;

import java.security.Principal;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import egovframework.example.document.service.PrivateDocumentService;
import egovframework.example.document.service.WorkspaceReadPolicy;
import jakarta.json.Json;
import jakarta.json.JsonObjectBuilder;

@Controller
@Profile("document-security-demo")
public class PrivateDocumentController {

	private final PrivateDocumentService documents;
	private final WorkspaceReadPolicy workspacePolicy;

	public PrivateDocumentController(PrivateDocumentService documents, WorkspaceReadPolicy workspacePolicy) {
		this.documents = documents;
		this.workspacePolicy = workspacePolicy;
	}

	@GetMapping(value = "/security-demo/privateDocument.do", produces = "application/json")
	@ResponseBody
	public String readDocument(@RequestParam("documentId") String documentId, Principal requester) {
		return json(documents.read(requester, documentId).response());
	}

	@GetMapping(value = "/security-demo/workspace.do", produces = "application/json")
	@ResponseBody
	public String readWorkspace(@RequestParam("workspaceId") String workspaceId, Principal requester) {
		workspacePolicy.requireRead(requester, workspaceId);
		return json(Map.of("id", workspaceId));
	}

	private static String json(Map<String, String> values) {
		// This JSP application has no MVC JSON converter; use its existing JSON-P dependency.
		JsonObjectBuilder builder = Json.createObjectBuilder();
		values.forEach(builder::add);
		return builder.build().toString();
	}
}
