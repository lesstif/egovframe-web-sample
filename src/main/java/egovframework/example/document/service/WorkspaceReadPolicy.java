package egovframework.example.document.service;

import java.security.Principal;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("document-security-demo")
public class WorkspaceReadPolicy {

	private final DemoDocumentStore store;

	public WorkspaceReadPolicy(DemoDocumentStore store) {
		this.store = store;
	}

	public static void requireAuthenticated(Principal requester) {
		if (requester == null || requester.getName() == null || requester.getName().isBlank()) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
		}
	}

	public void requireRead(Principal requester, String workspaceId) {
		requireAuthenticated(requester);
		if (!store.canReadWorkspace(requester.getName(), workspaceId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
	}
}
