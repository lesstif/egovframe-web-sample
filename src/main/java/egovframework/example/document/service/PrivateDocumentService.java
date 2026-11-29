package egovframework.example.document.service;

import java.security.Principal;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import egovframework.example.document.service.DemoDocumentStore.PrivateDocument;

@Service
@Profile("document-security-demo")
public class PrivateDocumentService {

	private final DemoDocumentStore store;
	private final WorkspaceReadPolicy workspacePolicy;

	public PrivateDocumentService(DemoDocumentStore store, WorkspaceReadPolicy workspacePolicy) {
		this.store = store;
		this.workspacePolicy = workspacePolicy;
	}

	public PrivateDocument read(Principal requester, String documentId) {
		WorkspaceReadPolicy.requireAuthenticated(requester);
		PrivateDocument document = store.findDocument(documentId);
		if (document == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		workspacePolicy.requireRead(requester, document.workspaceId());
		return document;
	}
}
