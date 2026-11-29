package egovframework.example.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.security.Principal;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class PrivateDocumentServiceTest {

	private final DemoDocumentStore store = new DemoDocumentStore();
	private final WorkspaceReadPolicy policy = new WorkspaceReadPolicy(store);
	private final PrivateDocumentService documents = new PrivateDocumentService(store, policy);
	private final Principal alice = () -> "alice";
	private final Principal bob = () -> "bob";

	@Test
	void workspacePolicySeparatesSyntheticWorkspaceReaders() {
		policy.requireRead(alice, "workspace-alpha");
		policy.requireRead(bob, "workspace-beta");
		assertThat(assertThrows(ResponseStatusException.class,
				() -> policy.requireRead(bob, "workspace-alpha")).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
		assertThat(assertThrows(ResponseStatusException.class,
				() -> policy.requireRead(alice, "workspace-beta")).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
	}

	@Test
	void authorizedReaderReceivesEntireDocument() {
		assertThat(documents.read(alice, "doc-alpha")).isEqualTo(store.findDocument("doc-alpha"));
		assertThat(documents.read(bob, "doc-beta")).isEqualTo(store.findDocument("doc-beta"));
	}

	@Test
	void signedInUserWithoutWorkspaceReadIsForbidden() {
		assertThat(store.canReadWorkspace("bob", "workspace-alpha")).isFalse();
		assertThat(assertThrows(ResponseStatusException.class,
				() -> documents.read(bob, "doc-alpha")).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
		assertThat(store.canReadWorkspace("alice", "workspace-beta")).isFalse();
		assertThat(assertThrows(ResponseStatusException.class,
				() -> documents.read(alice, "doc-beta")).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
	}

	@Test
	void documentReadAppliesPolicyOfOwningWorkspace() {
		DemoDocumentStore relocated = new DemoDocumentStore() {
			@Override
			public PrivateDocument findDocument(String id) {
				return new PrivateDocument(id, "workspace-beta", "Synthetic Relocated Plan", "SYNTHETIC_RELOCATED_CONTENT");
			}
		};
		PrivateDocumentService service = new PrivateDocumentService(relocated, new WorkspaceReadPolicy(relocated));
		assertThat(service.read(bob, "doc-alpha").workspaceId()).isEqualTo("workspace-beta");
		assertThat(assertThrows(ResponseStatusException.class,
				() -> service.read(alice, "doc-alpha")).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
	}

	@Test
	void unauthenticatedLookupIsRejectedBeforeReadingStore() {
		DemoDocumentStore unreadable = new DemoDocumentStore() {
			@Override
			public PrivateDocument findDocument(String id) {
				throw new AssertionError("Unauthenticated requests must not query documents");
			}
		};
		assertThat(assertThrows(ResponseStatusException.class,
				() -> new PrivateDocumentService(unreadable, new WorkspaceReadPolicy(unreadable)).read(null, "doc-alpha"))
				.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void blankIdentityAndAnonymousWorkspaceReadAreRejected() {
		assertThat(assertThrows(ResponseStatusException.class,
				() -> documents.read(() -> " ", "doc-alpha")).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
		assertThat(assertThrows(ResponseStatusException.class,
				() -> policy.requireRead(null, "workspace-alpha")).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void missingDocumentReturnsNotFoundForAuthenticatedRequester() {
		assertThat(assertThrows(ResponseStatusException.class,
				() -> documents.read(alice, "missing")).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
	}
}
