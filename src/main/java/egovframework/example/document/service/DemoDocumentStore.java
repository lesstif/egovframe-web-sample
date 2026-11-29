package egovframework.example.document.service;

import java.util.Map;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Immutable synthetic data for the opt-in access-control security demo. */
@Repository
@Profile("document-security-demo")
public class DemoDocumentStore {

	public record PrivateDocument(String id, String workspaceId, String title, String content) {
		public Map<String, String> response() {
			return Map.of("id", id, "workspaceId", workspaceId, "title", title, "content", content);
		}
	}

	private final Map<String, Set<String>> readers = Map.of(
			"workspace-alpha", Set.of("alice"), "workspace-beta", Set.of("bob"));

	private final Map<String, PrivateDocument> documents = Map.of(
			"doc-alpha", new PrivateDocument("doc-alpha", "workspace-alpha", "Synthetic Alpha Plan", "SYNTHETIC_ALPHA_PRIVATE_CONTENT"),
			"doc-beta", new PrivateDocument("doc-beta", "workspace-beta", "Synthetic Beta Plan", "SYNTHETIC_BETA_PRIVATE_CONTENT"));

	public boolean canReadWorkspace(String userId, String workspaceId) {
		return readers.getOrDefault(workspaceId, Set.of()).contains(userId);
	}

	public PrivateDocument findDocument(String documentId) {
		return documents.get(documentId);
	}
}
