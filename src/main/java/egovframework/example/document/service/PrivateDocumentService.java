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

	public PrivateDocumentService(DemoDocumentStore store) {
		this.store = store;
	}

	public PrivateDocument read(Principal requester, String documentId) {
		WorkspaceReadPolicy.requireAuthenticated(requester);
		PrivateDocument document = store.findDocument(documentId);
		if (document == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		return document;
	}
}
