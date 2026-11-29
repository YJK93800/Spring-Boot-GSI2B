<%@ page pageEncoding="UTF-8" %>
<%-- Vue "error" utilisée par Spring Boot pour toutes les erreurs (403, 404, 500…).
     Elle renvoie vers notre page d'erreur, qui lit le code dans jakarta.servlet.error.status_code. --%>
<jsp:forward page="/WEB-INF/views/error/error.jsp" />
