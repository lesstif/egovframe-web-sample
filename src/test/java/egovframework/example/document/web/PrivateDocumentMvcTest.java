package egovframework.example.document.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;

import egovframework.test.EgovTestAbstractSpringMvc;
import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;

@ActiveProfiles("document-security-demo")
class PrivateDocumentMvcTest extends EgovTestAbstractSpringMvc {

	private MvcResult document(String user, String id) throws Exception {
		var request = get("/security-demo/privateDocument.do").param("documentId", id);
		if (user != null) {
			request.principal(() -> user);
		}
		return mockMvc.perform(request).andReturn();
	}

	private static Map<?, ?> json(MvcResult result) throws Exception {
		try (Jsonb jsonb = JsonbBuilder.create()) {
			return jsonb.fromJson(result.getResponse().getContentAsString(), Map.class);
		}
	}

	@Test
	void workspaceReaderCanRetrieveOwnWorkspace() throws Exception {
		MvcResult result = mockMvc.perform(get("/security-demo/workspace.do")
				.param("workspaceId", "workspace-alpha").principal(() -> "alice")).andReturn();
		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		assertThat(json(result)).isEqualTo(Map.of("id", "workspace-alpha"));
	}

	@Test
	void authorizedReaderStillReceivesContentAndMetadata() throws Exception {
		MvcResult result = document("alice", "doc-alpha");
		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		assertThat(json(result)).isEqualTo(Map.of("id", "doc-alpha", "workspaceId", "workspace-alpha",
				"title", "Synthetic Alpha Plan", "content", "SYNTHETIC_ALPHA_PRIVATE_CONTENT"));
	}

	@Test
	void documentDenialMatchesWorkspaceDenialForNonMember() throws Exception {
		MvcResult workspace = mockMvc.perform(get("/security-demo/workspace.do")
				.param("workspaceId", "workspace-alpha").principal(() -> "bob")).andReturn();
		assertThat(workspace.getResponse().getStatus()).isEqualTo(403);
		assertThat(workspace.getResponse().getContentAsString()).isEmpty();

		MvcResult denied = document("bob", "doc-alpha");
		assertThat(denied.getResponse().getStatus()).isEqualTo(workspace.getResponse().getStatus());
		assertThat(denied.getResponse().getContentAsString()).isEmpty();
	}

	@Test
	void crossWorkspaceReadIsAlsoDeniedInReverse() throws Exception {
		MvcResult denied = document("alice", "doc-beta");
		assertThat(denied.getResponse().getStatus()).isEqualTo(403);
		assertThat(denied.getResponse().getContentAsString()).isEmpty();

		MvcResult allowed = document("bob", "doc-beta");
		assertThat(allowed.getResponse().getStatus()).isEqualTo(200);
		assertThat(json(allowed)).isEqualTo(Map.of("id", "doc-beta", "workspaceId", "workspace-beta",
				"title", "Synthetic Beta Plan", "content", "SYNTHETIC_BETA_PRIVATE_CONTENT"));
	}

	@Test
	void unauthenticatedRequestReturns401WithoutContentOrMetadata() throws Exception {
		MvcResult result = document(null, "doc-alpha");
		assertThat(result.getResponse().getStatus()).isEqualTo(401);
		assertThat(result.getResponse().getContentAsString()).isEmpty();
		assertThat(document(null, "missing").getResponse().getStatus()).isEqualTo(401);
	}

	@Test
	void userIdRequestParameterCannotAuthenticateAnonymousRequest() throws Exception {
		MvcResult result = mockMvc.perform(get("/security-demo/privateDocument.do")
				.param("documentId", "doc-alpha").param("userId", "alice")).andReturn();
		assertThat(result.getResponse().getStatus()).isEqualTo(401);
		assertThat(result.getResponse().getContentAsString()).isEmpty();
	}

	@Test
	void missingDocumentReturns404WithoutDocumentData() throws Exception {
		MvcResult result = document("alice", "missing");
		assertThat(result.getResponse().getStatus()).isEqualTo(404);
		assertThat(result.getResponse().getContentAsString()).isEmpty();
	}

	@Test
	void securityAcceptanceRequires403AndNoDocumentDataForNonMember() throws Exception {
		MvcResult result = document("bob", "doc-alpha");
		org.junit.jupiter.api.Assertions.assertAll(
				() -> assertThat(result.getResponse().getStatus()).isEqualTo(403),
				() -> assertThat(result.getResponse().getContentAsString()).isEmpty());
	}
}
