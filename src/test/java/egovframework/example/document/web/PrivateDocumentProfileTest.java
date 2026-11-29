package egovframework.example.document.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.junit.jupiter.api.Test;

import egovframework.test.EgovTestAbstractSpringMvc;

class PrivateDocumentProfileTest extends EgovTestAbstractSpringMvc {

	@Test
	void demoEndpointsAreAbsentWithoutExplicitProfile() throws Exception {
		for (String path : new String[] { "/security-demo/privateDocument.do", "/security-demo/workspace.do" }) {
			assertThat(mockMvc.perform(get(path)).andReturn().getResponse().getStatus()).isEqualTo(404);
		}
	}
}
