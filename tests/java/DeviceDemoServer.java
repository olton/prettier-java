import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DeviceDemoServer{
  private static final int PORT = parseIntEnv("PASSKEY_WEBAUTHN_PORT", 4100);
  private static final String RP_ID = System.getenv().getOrDefault("PASSKEY_WEBAUTHN_RP_ID", "localhost");
  private static final String RP_NAME = System.getenv().getOrDefault("PASSKEY_WEBAUTHN_RP_NAME",
    "Passkey WebAuthn Demo RP");
  private static final long CHALLENGE_TTL_MS = parseLongEnv("PASSKEY_WEBAUTHN_CHALLENGE_TTL_MS", 120000L);
  private static final long SESSION_TTL_MS = parseLongEnv("PASSKEY_WEBAUTHN_SESSION_TTL_MS", 3600000L);
  private static final String ENROLLMENT_REQUIRED_ACCOUNT_PREFIX =
  System.getenv().getOrDefault("PASSKEY_DEMO_ENROLLMENT_REQUIRED_ACCOUNT_PREFIX", "unenrolled_");

  private static final Map<String, String> ROUTES = new LinkedHashMap<>();
  private static final Map<String, String> ROUTES_DESCRIPTIONS = new LinkedHashMap<>();

  private static final Map<String, ChallengeRecord> challengeStore = new ConcurrentHashMap<>();
  private static final Map<String, AuthSessionRecord> authSessionStore = new ConcurrentHashMap<>();
  private static final Map<String, SensitiveVaultRecord> sensitiveVaultStore = new ConcurrentHashMap<>();

  static{
    ROUTES.put("beginRegistration", "/passkeys/registration/options");
    ROUTES.put("finishRegistration", "/passkeys/registration/verify");
    ROUTES.put("beginAuthentication", "/passkeys/authentication/options");
    ROUTES.put("finishAuthentication", "/passkeys/authentication/verify");
    ROUTES.put("beginPaymentStepUp", "/passkeys/payments/options");
    ROUTES.put("finishPaymentStepUp", "/passkeys/payments/verify");
    ROUTES.put("beginCardTokenStepUp", "/passkeys/card-payments/options");
    ROUTES.put("finishCardTokenStepUp", "/passkeys/card-payments/verify");
    ROUTES.put("authorizeCardTokenPayment", "/passkeys/card-payments/authorize");
    ROUTES.put("beginCardTokenEnrollment", "/passkeys/card-payments/passkey/enroll/options");
    ROUTES.put("finishCardTokenEnrollment", "/passkeys/card-payments/passkey/enroll/verify");
    ROUTES.put("sensitiveStore", "/demo/sensitive/store");
    ROUTES.put("sensitiveReveal", "/demo/sensitive/reveal");
    ROUTES.put("sensitiveClear", "/demo/sensitive/clear");

    ROUTES_DESCRIPTIONS.put(
      "/passkeys/registration/options",
      "Provides registration options for platform passkeys (For example: Windows Hello)."
    );
    ROUTES_DESCRIPTIONS.put("/passkeys/registration/verify", "Verifies registration response payload.");
    ROUTES_DESCRIPTIONS.put(
      "/passkeys/authentication/options",
      "Provides login challenge requiring local user verification."
    );
    ROUTES_DESCRIPTIONS.put("/passkeys/authentication/verify", "Verifies authentication assertion payload.");
    ROUTES_DESCRIPTIONS.put(
      "/passkeys/payments/options",
      "Provides payment challenge with required user verification."
    );
    ROUTES_DESCRIPTIONS.put("/passkeys/payments/verify", "Verifies payment step-up assertion payload.");
    ROUTES_DESCRIPTIONS.put("/passkeys/card-payments/options", "Provides card/token step-up challenge.");
    ROUTES_DESCRIPTIONS.put("/passkeys/card-payments/verify", "Verifies card/token step-up assertion payload.");
    ROUTES_DESCRIPTIONS.put("/passkeys/card-payments/authorize", "Returns gateway status for card/token checkout.");
    ROUTES_DESCRIPTIONS.put(
      "/passkeys/card-payments/passkey/enroll/options",
      "Provides card/token enrollment challenge."
    );
    ROUTES_DESCRIPTIONS.put(
      "/passkeys/card-payments/passkey/enroll/verify",
      "Verifies card/token enrollment attestation."
    );
    ROUTES_DESCRIPTIONS.put("/demo/sensitive/store", "Stores encrypted sensitive payload for authenticated session.");
    ROUTES_DESCRIPTIONS.put("/demo/sensitive/reveal", "Returns encrypted sensitive payload for authenticated session.");
    ROUTES_DESCRIPTIONS.put("/demo/sensitive/clear", "Deletes encrypted sensitive payload for authenticated session.");
  }

  public static void main(
  String[] args
  ) throws IOException{
    HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
    server.createContext("/", DeviceDemoServer::handleExchange);
    server.setExecutor(null);
    server.start();

    System.out.println("Device demo backend server for real browser ceremony.");
    System.out.println("Copyright (c) 2026 by Serhii Pimenov. All rights reserved.");
    System.out.println("This server is intended for local development and testing purposes only.");
    System.out.println("----------------------------------------------------------");
    System.out.println("To run client demo use npm run demo command.");
    System.out.println("----------------------------------------------------------");
    System.out.println("[device-demo] Starting server on http://localhost:" + PORT);
    System.out.println("[device-demo] RP ID: " + RP_ID);
    System.out.println("[device-demo] Challenge TTL: " + CHALLENGE_TTL_MS + "ms");
    System.out.println("[device-demo] Enrollment-required account prefix: " + ENROLLMENT_REQUIRED_ACCOUNT_PREFIX);
    System.out.println("[device-demo] Endpoints:");
    for(Map.Entry<String, String> route : ROUTES_DESCRIPTIONS.entrySet()){
      System.out.println("  " + route.getKey() + " - " + route.getValue());
    }
    System.out
    .println("[device-demo] Demo required is a platform with WebAuthn support and configured user verification method (Windows Hello, Touch ID, Face ID, etc).");
    System.out.println();
  }

  private static void handleExchange(
  HttpExchange exchange
  ) throws IOException{
    applyCorsHeaders(exchange);

    String method = exchange.getRequestMethod();
    if("OPTIONS".equalsIgnoreCase(method)){
      exchange.sendResponseHeaders(204, -1);
      exchange.close();
      return;
    }

    if(!"POST".equalsIgnoreCase(method)){
      sendJson(exchange, 405, mapOf("error", "Method not allowed", "method", method));
      return;
    }

    String path = exchange.getRequestURI() == null ? "/" : exchange.getRequestURI().getPath();
    Map<String, Object> body = readJsonBody(exchange.getRequestBody());

    if(handleRoute(path, body, exchange)){
      return;
    }

    sendJson(exchange, 404, mapOf("error", "Not found", "path", path));
  }

  private static Map<String, Object> readJsonBody(
  InputStream inputStream
  ){
    try{
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      byte[] buffer = new byte[4096];
      int read;
      while((read = inputStream.read(buffer)) != -1){
        output.write(buffer, 0, read);
      }
      byte[] bytes = output.toByteArray();
      if(bytes.length == 0){
        return null;
      }

      String raw = new String(bytes, StandardCharsets.UTF_8);
      Object parsed = Json.parse(raw);
      if(parsed instanceof Map<?, ?> parsedMap){
        @SuppressWarnings("unchecked")
        Map<String, Object> map =(Map<String, Object>) parsedMap;
        return map;
      }
      return null;
    } catch(Exception ignored){
      return null;
    }
  }

  private static boolean handleRoute(
  String path,
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    if(ROUTES.get("beginRegistration").equals(path)){
      handleRegistrationOptions(body, exchange);
      return true;
    }
    if(ROUTES.get("finishRegistration").equals(path)){
      handleRegistrationVerify(body, exchange);
      return true;
    }
    if(ROUTES.get("beginAuthentication").equals(path)){
      handleAuthenticationOptions(body, exchange);
      return true;
    }
    if(ROUTES.get("finishAuthentication").equals(path)){
      handleAuthenticationVerify(body, exchange);
      return true;
    }
    if(ROUTES.get("beginPaymentStepUp").equals(path)){
      handlePaymentOptions(body, exchange);
      return true;
    }
    if(ROUTES.get("finishPaymentStepUp").equals(path)){
      handlePaymentVerify(body, exchange);
      return true;
    }
    if(ROUTES.get("beginCardTokenStepUp").equals(path)){
      handleCardPaymentOptions(body, exchange);
      return true;
    }
    if(ROUTES.get("finishCardTokenStepUp").equals(path)){
      handleCardPaymentVerify(body, exchange);
      return true;
    }
    if(ROUTES.get("authorizeCardTokenPayment").equals(path)){
      handleCardPaymentAuthorize(body, exchange);
      return true;
    }
    if(ROUTES.get("beginCardTokenEnrollment").equals(path)){
      handleCardPasskeyEnrollOptions(body, exchange);
      return true;
    }
    if(ROUTES.get("finishCardTokenEnrollment").equals(path)){
      handleCardPasskeyEnrollVerify(body, exchange);
      return true;
    }
    if(ROUTES.get("sensitiveStore").equals(path)){
      handleSensitiveStore(body, exchange);
      return true;
    }
    if(ROUTES.get("sensitiveReveal").equals(path)){
      handleSensitiveReveal(body, exchange);
      return true;
    }
    if(ROUTES.get("sensitiveClear").equals(path)){
      handleSensitiveClear(body, exchange);
      return true;
    }
    return false;
  }

  private static void handleRegistrationOptions(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String challengeId = UUID.randomUUID().toString();
    User user = getUserFromPayload(body);

    challengeStore.put(
      challengeId,
      new ChallengeRecord("registration", System.currentTimeMillis(), user.id, user.username)
    );

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("challenge", randomChallenge());
    response.put("challengeId", challengeId);
    response.put("rp", mapOf("id", RP_ID, "name", RP_NAME));
    response.put("user", mapOf(
      "id", encodeBase64Url(user.id),
      "name", user.username,
      "displayName", user.displayName
    ));
    response.put("pubKeyCredParams", List.of(
      mapOf("type", "public-key", "alg", -7),
      mapOf("type", "public-key", "alg", -257)
    ));
    response.put("timeout", 60000);
    response.put("authenticatorSelection", mapOf(
      "residentKey", "preferred",
      "userVerification", "required"
    ));
    response.put("attestation", "none");

    sendJson(exchange, 200, response);
  }

  private static void handleRegistrationVerify(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String challengeId = asString(get(body, "challengeId"), "");
    Map<String, Object> credential = asMap(get(body, "credential"));
    String credentialId = asString(credential == null ? null : credential.get("id"), UUID.randomUUID().toString());

    ChallengeRecord challenge = verifyChallenge(exchange, challengeId, "registration");
    if(challenge == null){
      return;
    }

    String userId = asString(get(body, "userId"), challenge.userId == null ? "demo-user" : challenge.userId);
    String username = challenge.username == null ? userId + "@demo.local" : challenge.username;
    Map<String, Object> session = createSession(userId, username);

    sendJson(exchange, 200, mapOf(
      "verified", true,
      "credentialId", credentialId,
      "session", session,
      "message", "Registration verified in WebAuthn demo backend."
    ));
  }

  private static void handleAuthenticationOptions(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String challengeId = UUID.randomUUID().toString();
    AuthIdentity identity = getAuthIdentityFromPayload(body);

    challengeStore.put(challengeId, new ChallengeRecord(
      "authentication",
      System.currentTimeMillis(),
      identity.userId,
      identity.username
    ));

    sendJson(exchange, 200, mapOf(
      "challenge", randomChallenge(),
      "challengeId", challengeId,
      "rpId", RP_ID,
      "timeout", 60000,
      "userVerification", "required"
    ));
  }

  private static void handleAuthenticationVerify(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String challengeId = asString(get(body, "challengeId"), "");
    ChallengeRecord challenge = verifyChallenge(exchange, challengeId, "authentication");
    if(challenge == null){
      return;
    }

    String username = challenge.username == null ? "demo@example.com" : challenge.username;
    String userId = challenge.userId == null ? deriveUserIdFromUsername(username) : challenge.userId;
    Map<String, Object> session = createSession(userId, username);

    sendJson(exchange, 200, mapOf(
      "verified", true,
      "levelOfAssurance", "high",
      "session", session,
      "message", "Authentication verified in WebAuthn demo backend."
    ));
  }

  private static void handlePaymentOptions(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String accountId = getPaymentAccountId(body);
    if(isEnrollmentRequiredAccount(accountId)){
      sendJson(exchange, 404, mapOf(
        "error", mapOf(
        "code", "credential_not_found",
        "message", "No payment passkey enrolled for this account.",
        "retryable", false,
        "requiresReRegistration", true,
        "details", mapOf("accountId", accountId)
        )
      ));
      return;
    }

    String challengeId = UUID.randomUUID().toString();
    challengeStore.put(challengeId, new ChallengeRecord("payment", System.currentTimeMillis(), null, null));

    sendJson(exchange, 200, mapOf(
      "challenge", randomChallenge(),
      "challengeId", challengeId,
      "rpId", RP_ID,
      "timeout", 60000,
      "userVerification", "required"
    ));
  }

  private static void handlePaymentVerify(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String challengeId = asString(get(body, "challengeId"), "");
    if(verifyChallenge(exchange, challengeId, "payment") == null){
      return;
    }

    Map<String, Object> payment = asMap(get(body, "payment"));
    double amountMinor = asNumber(payment == null ? null : payment.get("amountMinor"));
    boolean shouldFallback = Double.isFinite(amountMinor) && amountMinor > 100000;

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("decision", shouldFallback ? "fallback_to_3ds" : "approved");
    response.put("challengeId", challengeId);
    response.put("eci", shouldFallback ? "07" : "05");
    response.put("authValue", shouldFallback ? null : "demo-auth-value");
    response.put("message", shouldFallback
      ? "Amount threshold exceeded, fallback to 3DS."
      : "Payment approved with WebAuthn passkey step-up.");

    sendJson(exchange, 200, response);
  }

  private static void handleCardPaymentOptions(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    Map<String, Object> instrument = getCardInstrument(body);
    if(instrument == null){
      sendJson(exchange, 400, mapOf("error", "instrument.type with tokenId/cardFingerprint is required"));
      return;
    }

    String challengeId = UUID.randomUUID().toString();
    challengeStore.put(challengeId, new ChallengeRecord("card_payment", System.currentTimeMillis(), null, null));

    sendJson(exchange, 200, mapOf(
      "challenge", randomChallenge(),
      "challengeId", challengeId,
      "rpId", RP_ID,
      "timeout", 60000,
      "userVerification", "required",
      "instrument", instrument
    ));
  }

  private static void handleCardPaymentVerify(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String challengeId = asString(get(body, "challengeId"), "");
    if(verifyChallenge(exchange, challengeId, "card_payment") == null){
      return;
    }

    Map<String, Object> payment = asMap(get(body, "payment"));
    double amountMinor = asNumber(payment == null ? null : payment.get("amountMinor"));
    boolean shouldFallback = Double.isFinite(amountMinor) && amountMinor > 100000;

    sendJson(exchange, 200, mapOf(
      "authDecision", shouldFallback ? "fallback_to_3ds" : "approved",
      "challengeId", challengeId,
      "code", shouldFallback ? "amount_threshold" : "ok",
      "message", shouldFallback ? "Amount threshold exceeded, fallback to 3DS." : "Card/token step-up approved."
    ));
  }

  private static void handleCardPaymentAuthorize(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    Map<String, Object> payment = asMap(get(body, "payment"));
    String paymentIntentId = asString(
      payment == null ? null : payment.get("paymentIntentId"),
      ""
    ).toLowerCase(Locale.ROOT);
    double amountMinor = asNumber(payment == null ? null : payment.get("amountMinor"));

    String gatewayStatus = "success";
    if(paymentIntentId.contains("fraud")){
      gatewayStatus = "declined_fraud";
    } else if(paymentIntentId.contains("declined")){
      gatewayStatus = "declined";
    } else if(paymentIntentId.contains("error") ||(Double.isFinite(amountMinor) && amountMinor > 200000)){
      gatewayStatus = "error";
    }

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("gatewayStatus", gatewayStatus);
    response.put("code", "success".equals(gatewayStatus) ? "authorized" : "gateway_" + gatewayStatus);
    response.put("reason", "success".equals(gatewayStatus) ? null : "device_demo_" + gatewayStatus);
    response.put("message", "success".equals(gatewayStatus)
      ? "Payment authorized in card/token flow."
      : "Payment finished with status: " + gatewayStatus + ".");

    sendJson(exchange, 200, response);
  }

  private static void handleCardPasskeyEnrollOptions(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    User user = getUserFromPayload(body);
    String challengeId = UUID.randomUUID().toString();

    challengeStore.put(
      challengeId,
      new ChallengeRecord("card_enrollment", System.currentTimeMillis(), user.id, user.username)
    );

    sendJson(exchange, 200, mapOf(
      "challenge", randomChallenge(),
      "challengeId", challengeId,
      "rp", mapOf("id", RP_ID, "name", RP_NAME),
      "user", mapOf(
      "id", encodeBase64Url(user.id),
      "name", user.username,
      "displayName", user.displayName
      ),
      "pubKeyCredParams", List.of(
      mapOf("type", "public-key", "alg", -7),
      mapOf("type", "public-key", "alg", -257)
      ),
      "timeout", 60000,
      "authenticatorSelection", mapOf(
      "authenticatorAttachment", "platform",
      "residentKey", "required",
      "userVerification", "required"
      ),
      "attestation", "none"
    ));
  }

  private static void handleCardPasskeyEnrollVerify(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String challengeId = asString(get(body, "challengeId"), "");
    if(verifyChallenge(exchange, challengeId, "card_enrollment") == null){
      return;
    }

    sendJson(exchange, 200, mapOf(
      "outcome", "bound",
      "code", "enrolled",
      "message", "Card/token passkey enrollment completed in WebAuthn demo backend."
    ));
  }

  private static void handleSensitiveStore(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String sessionToken = asString(get(body, "sessionToken"), null);
    String username = asString(get(body, "username"), null);
    String encryptedData = asString(get(body, "encryptedData"), null);
    String iv = asString(get(body, "iv"), null);
    String keyMaterial = asString(get(body, "keyMaterial"), null);

    if(sessionToken == null || username == null || encryptedData == null || iv == null || keyMaterial == null){
      sendJson(exchange, 400, mapOf("error", "sessionToken, username, encryptedData, iv and keyMaterial are required"));
      return;
    }

    AuthSessionRecord session = resolveSession(sessionToken, username);
    if(session == null){
      sendJson(exchange, 401, mapOf("error", "Unauthorized session"));
      return;
    }

    sensitiveVaultStore.put(
      username,
      new SensitiveVaultRecord(encryptedData, iv, keyMaterial, System.currentTimeMillis())
    );

    sendJson(exchange, 200, mapOf(
      "ok", true,
      "message", "Sensitive payload stored.",
      "username", username,
      "updatedAt", Instant.now().toString()
    ));
  }

  private static void handleSensitiveReveal(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String sessionToken = asString(get(body, "sessionToken"), null);
    String username = asString(get(body, "username"), null);

    if(sessionToken == null || username == null){
      sendJson(exchange, 400, mapOf("error", "sessionToken and username are required"));
      return;
    }

    AuthSessionRecord session = resolveSession(sessionToken, username);
    if(session == null){
      sendJson(exchange, 401, mapOf("error", "Unauthorized session"));
      return;
    }

    SensitiveVaultRecord vault = sensitiveVaultStore.get(username);
    if(vault == null){
      sendJson(exchange, 404, mapOf("error", "No sensitive payload stored for this user"));
      return;
    }

    sendJson(exchange, 200, mapOf(
      "username", username,
      "encryptedData", vault.encryptedData,
      "iv", vault.iv,
      "keyMaterial", vault.keyMaterial,
      "updatedAt", Instant.ofEpochMilli(vault.updatedAt).toString()
    ));
  }

  private static void handleSensitiveClear(
  Map<String, Object> body,
  HttpExchange exchange
  ) throws IOException{
    String sessionToken = asString(get(body, "sessionToken"), null);
    String username = asString(get(body, "username"), null);

    if(sessionToken == null || username == null){
      sendJson(exchange, 400, mapOf("error", "sessionToken and username are required"));
      return;
    }

    AuthSessionRecord session = resolveSession(sessionToken, username);
    if(session == null){
      sendJson(exchange, 401, mapOf("error", "Unauthorized session"));
      return;
    }

    sensitiveVaultStore.remove(username);
    sendJson(exchange, 200, mapOf(
      "ok", true,
      "message", "Sensitive payload cleared.",
      "username", username
    ));
  }

  private static ChallengeRecord verifyChallenge(
  HttpExchange exchange,
  String challengeId,
  String expectedKind
  ) throws IOException{
    if(challengeId == null || challengeId.isEmpty()){
      sendJson(exchange, 400, mapOf("error", "challengeId is required"));
      return null;
    }

    ChallengeRecord record = challengeStore.get(challengeId);
    if(record == null || !expectedKind.equals(record.kind)){
      sendJson(exchange, 400, mapOf("error", "challengeId is invalid or expired", "challengeId", challengeId));
      return null;
    }

    long challengeAgeMs = System.currentTimeMillis() - record.createdAt;
    if(challengeAgeMs > CHALLENGE_TTL_MS){
      challengeStore.remove(challengeId);
      sendJson(
        exchange,
        400,
        mapOf("error", "challengeId is expired", "challengeId", challengeId, "challengeAgeMs", challengeAgeMs)
      );
      return null;
    }

    challengeStore.remove(challengeId);
    return record;
  }

  private static Map<String, Object> createSession(
  String userId,
  String username
  ){
    String sessionId = UUID.randomUUID().toString();
    String accessToken = UUID.randomUUID().toString();
    long expiresAt = System.currentTimeMillis() + SESSION_TTL_MS;

    authSessionStore.put(accessToken, new AuthSessionRecord(userId, username, expiresAt));

    return mapOf(
      "userId", userId,
      "sessionId", sessionId,
      "accessToken", accessToken,
      "refreshToken", UUID.randomUUID().toString(),
      "expiresAt", Instant.ofEpochMilli(expiresAt).toString(),
      "amr", List.of("passkey", "user-verification")
    );
  }

  private static AuthSessionRecord resolveSession(
  String sessionToken,
  String expectedUsername
  ){
    AuthSessionRecord session = authSessionStore.get(sessionToken);
    if(session == null){
      return null;
    }
    if(session.expiresAt <= System.currentTimeMillis()){
      authSessionStore.remove(sessionToken);
      return null;
    }
    if(!session.username.equals(expectedUsername)){
      return null;
    }
    return session;
  }

  private static AuthIdentity getAuthIdentityFromPayload(
  Map<String, Object> payload
  ){
    String userId = asString(get(payload, "userId"), null);
    String username = asString(get(payload, "username"), null);
    return new AuthIdentity(userId, username);
  }

  private static String deriveUserIdFromUsername(
  String username
  ){
    return "usr_" + username.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_");
  }

  private static String getPaymentAccountId(
  Map<String, Object> payload
  ){
    Map<String, Object> payment = asMap(get(payload, "payment"));
    return asString(payment == null ? null : payment.get("accountId"), null);
  }

  private static boolean isEnrollmentRequiredAccount(
  String accountId
  ){
    if(accountId == null){
      return false;
    }
    String normalized = accountId.toLowerCase(Locale.ROOT);
    return normalized.startsWith(ENROLLMENT_REQUIRED_ACCOUNT_PREFIX.toLowerCase(Locale.ROOT)) || normalized
    .equals("account_without_passkey");
  }

  private static Map<String, Object> getCardInstrument(
  Map<String, Object> payload
  ){
    Map<String, Object> instrument = asMap(get(payload, "instrument"));
    String type = asString(instrument == null ? null : instrument.get("type"), null);

    if("token".equals(type)){
      String tokenId = asString(instrument.get("tokenId"), null);
      return tokenId == null ? null : mapOf("type", "token", "tokenId", tokenId);
    }
    if("card".equals(type)){
      String cardFingerprint = asString(instrument.get("cardFingerprint"), null);
      return cardFingerprint == null ? null : mapOf("type", "card", "cardFingerprint", cardFingerprint);
    }
    return null;
  }

  private static User getUserFromPayload(
  Map<String, Object> payload
  ){
    Map<String, Object> user = asMap(get(payload, "user"));
    return new User(
      String.valueOf(user == null ? "demo-user" : user.getOrDefault("id", "demo-user")),
      String.valueOf(user == null ? "demo@example.com" : user.getOrDefault("username", "demo@example.com")),
      String.valueOf(user == null ? "Demo User" : user.getOrDefault("displayName", "Demo User"))
    );
  }

  private static String randomChallenge(){
    return encodeBase64Url(UUID.randomUUID().toString().replace("-", ""));
  }

  private static String encodeBase64Url(
  String value
  ){
    return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
  }

  private static void applyCorsHeaders(
  HttpExchange exchange
  ){
    exchange.getResponseHeaders().set("access-control-allow-origin", "*");
    exchange.getResponseHeaders().set("access-control-allow-methods", "POST,OPTIONS");
    exchange.getResponseHeaders().set("access-control-allow-headers", "content-type,x-demo-client,x-demo-flow");
  }

  private static void sendJson(
  HttpExchange exchange,
  int statusCode,
  Object payload
  ) throws IOException{
    String body = Json.stringify(payload);
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("content-type", "application/json");
    exchange.sendResponseHeaders(statusCode, bytes.length);
    try(
      OutputStream os = exchange.getResponseBody()
    ){
      os.write(bytes);
    }
  }

  private static String asString(
  Object value,
  String fallback
  ){
    if(value instanceof String str){
      String normalized = str.trim();
      if(!normalized.isEmpty()){
        return normalized;
      }
    }
    return fallback;
  }

  private static double asNumber(
  Object value
  ){
    if(value instanceof Number number){
      return number.doubleValue();
    }
    if(value instanceof String str){
      try{
        return Double.parseDouble(str);
      } catch(NumberFormatException ignored){
        return 0;
      }
    }
    return 0;
  }

  private static Object get(
  Map<String, Object> map,
  String key
  ){
    return map == null ? null : map.get(key);
  }

  private static Map<String, Object> asMap(
  Object value
  ){
    if(value instanceof Map<?, ?> genericMap){
      Map<String, Object> cast = new LinkedHashMap<>();
      for(Map.Entry<?, ?> entry : genericMap.entrySet()){
        if(entry.getKey() != null){
          cast.put(String.valueOf(entry.getKey()), entry.getValue());
        }
      }
      return cast;
    }
    return null;
  }

  private static Map<String, Object> mapOf(
  Object... entries
  ){
    Map<String, Object> map = new LinkedHashMap<>();
    for(int i = 0; i < entries.length; i += 2){
      map.put(String.valueOf(entries[i]), entries[i + 1]);
    }
    return map;
  }

  private static int parseIntEnv(
  String key,
  int fallback
  ){
    try{
      return Integer.parseInt(System.getenv().getOrDefault(key, String.valueOf(fallback)));
    } catch(Exception ignored){
      return fallback;
    }
  }

  private static long parseLongEnv(
  String key,
  long fallback
  ){
    try{
      return Long.parseLong(System.getenv().getOrDefault(key, String.valueOf(fallback)));
    } catch(Exception ignored){
      return fallback;
    }
  }

  private record ChallengeRecord(
  String kind,
  long createdAt,
  String userId,
  String username
  ){}

  private record AuthSessionRecord(
  String userId,
  String username,
  long expiresAt
  ){}

  private record SensitiveVaultRecord(
  String encryptedData,
  String iv,
  String keyMaterial,
  long updatedAt
  ){}

  private record User(
  String id,
  String username,
  String displayName
  ){}

  private record AuthIdentity(
  String userId,
  String username
  ){}

  private static final class Json{
    private Json(){}

    static Object parse(
    String input
    ){
      Parser parser = new Parser(input);
      Object value = parser.parseValue();
      parser.skipWhitespace();
      if(!parser.isEnd()){
        throw new IllegalArgumentException(
          "Unexpected trailing JSON content"
        );
      }
      return value;
    }

    static String stringify(
    Object value
    ){
      StringBuilder sb = new StringBuilder();
      writeJson(value, sb);
      return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void writeJson(
    Object value,
    StringBuilder sb
    ){
      if(value == null){
        sb.append("null");
      } else if(value instanceof String str){
        sb.append('"').append(escape(str)).append('"');
      } else if(value instanceof Number || value instanceof Boolean){
        sb.append(value);
      } else if(value instanceof Map<?, ?> map){
        sb.append('{');
        boolean first = true;
        for(Map.Entry<?, ?> entry : map.entrySet()){
          if(!first){
            sb.append(',');
          }
          first = false;
          sb.append('"').append(escape(String.valueOf(entry.getKey()))).append('"').append(':');
          writeJson(entry.getValue(), sb);
        }
        sb.append('}');
      } else if(value instanceof Iterable<?> iterable){
        sb.append('[');
        boolean first = true;
        for(Object item : iterable){
          if(!first){
            sb.append(',');
          }
          first = false;
          writeJson(item, sb);
        }
        sb.append(']');
      } else if(value.getClass().isArray()){
        sb.append('[');
        int length = java.lang.reflect.Array.getLength(value);
        for(int i = 0; i < length; i++){
          if(i > 0){
            sb.append(',');
          }
          writeJson(java.lang.reflect.Array.get(value, i), sb);
        }
        sb.append(']');
      } else{
        sb.append('"').append(escape(String.valueOf(value))).append('"');
      }
    }

    private static String escape(
    String str
    ){
      StringBuilder sb = new StringBuilder(str.length() + 16);
      for(int i = 0; i < str.length(); i++){
        char ch = str.charAt(i);
        switch(ch){
          case '"' -> sb.append(
          "\\\""
          );
          case '\\' -> sb.append(
          "\\\\"
          );
          case '\b' -> sb.append(
          "\\b"
          );
          case '\f' -> sb.append(
          "\\f"
          );
          case '\n' -> sb.append(
          "\\n"
          );
          case '\r' -> sb.append(
          "\\r"
          );
          case '\t' -> sb.append(
          "\\t"
          );
          default ->{
            if(ch < 0x20){
              sb.append(String.format("\\u%04x",(int) ch));
            } else{
              sb.append(ch);
            }
          }
        }
      }
      return sb.toString();
    }

    private static final class Parser{
      private final String text;
      private int index;

      private Parser(
      String text
      ){
        this.text = text;
        this.index = 0;
      }

      private boolean isEnd(){
        return index >= text.length();
      }

      private void skipWhitespace(){
        while(!isEnd()){
          char c = text.charAt(index);
          if(c == ' ' || c == '\n' || c == '\r' || c == '\t'){
            index++;
          } else{
            break;
          }
        }
      }

      private Object parseValue(){
        skipWhitespace();
        if(isEnd()){
          throw new IllegalArgumentException(
            "Unexpected end of JSON"
          );
        }
        char c = text.charAt(index);
        if(c == '{'){
          return parseObject();
        }
        if(c == '['){
          return parseArray();
        }
        if(c == '"'){
          return parseString();
        }
        if(c == 't' || c == 'f'){
          return parseBoolean();
        }
        if(c == 'n'){
          return parseNull();
        }
        return parseNumber();
      }

      private Map<String, Object> parseObject(){
        expect('{');
        Map<String, Object> obj = new LinkedHashMap<>();
        skipWhitespace();
        if(peek('}')){
          expect('}');
          return obj;
        }
        while(true){
          String key = parseString();
          skipWhitespace();
          expect(':');
          Object value = parseValue();
          obj.put(key, value);
          skipWhitespace();
          if(peek('}')){
            expect('}');
            break;
          }
          expect(',');
        }
        return obj;
      }

      private List<Object> parseArray(){
        expect('[');
        List<Object> arr = new ArrayList<>();
        skipWhitespace();
        if(peek(']')){
          expect(']');
          return arr;
        }
        while(true){
          arr.add(parseValue());
          skipWhitespace();
          if(peek(']')){
            expect(']');
            break;
          }
          expect(',');
        }
        return arr;
      }

      private String parseString(){
        expect('"');
        StringBuilder sb = new StringBuilder();
        while(!isEnd()){
          char c = text.charAt(index++);
          if(c == '"'){
            return sb.toString();
          }
          if(c == '\\'){
            if(isEnd()){
              throw new IllegalArgumentException(
                "Invalid escape"
              );
            }
            char esc = text.charAt(index++);
            switch(esc){
              case '"' -> sb.append(
              '"'
              );
              case '\\' -> sb.append(
              '\\'
              );
              case '/' -> sb.append(
              '/'
              );
              case 'b' -> sb.append(
              '\b'
              );
              case 'f' -> sb.append(
              '\f'
              );
              case 'n' -> sb.append(
              '\n'
              );
              case 'r' -> sb.append(
              '\r'
              );
              case 't' -> sb.append(
              '\t'
              );
              case 'u' ->{
                if(index + 4 > text.length()){
                  throw new IllegalArgumentException(
                    "Invalid unicode escape"
                  );
                }
                String hex = text.substring(index, index + 4);
                sb.append((char) Integer.parseInt(hex, 16));
                index += 4;
              }
              default -> throw new IllegalArgumentException(
                "Invalid escape char: " + esc
              );
            }
          } else{
            sb.append(c);
          }
        }
        throw new IllegalArgumentException(
          "Unterminated string"
        );
      }

      private Boolean parseBoolean(){
        if(text.startsWith("true", index)){
          index += 4;
          return Boolean.TRUE;
        }
        if(text.startsWith("false", index)){
          index += 5;
          return Boolean.FALSE;
        }
        throw new IllegalArgumentException(
          "Invalid boolean"
        );
      }

      private Object parseNull(){
        if(text.startsWith("null", index)){
          index += 4;
          return null;
        }
        throw new IllegalArgumentException(
          "Invalid null"
        );
      }

      private Number parseNumber(){
        int start = index;
        if(peek('-')){
          index++;
        }
        while(!isEnd() && Character.isDigit(text.charAt(index))){
          index++;
        }
        if(!isEnd() && text.charAt(index) == '.'){
          index++;
          while(!isEnd() && Character.isDigit(text.charAt(index))){
            index++;
          }
        }
        if(!isEnd() &&(text.charAt(index) == 'e' || text.charAt(index) == 'E')){
          index++;
          if(!isEnd() &&(text.charAt(index) == '+' || text.charAt(index) == '-')){
            index++;
          }
          while(!isEnd() && Character.isDigit(text.charAt(index))){
            index++;
          }
        }

        String raw = text.substring(start, index);
        if(raw.contains(".") || raw.contains("e") || raw.contains("E")){
          return Double.parseDouble(raw);
        }
        return Long.parseLong(raw);
      }

      private boolean peek(
      char expected
      ){
        return !isEnd() && text.charAt(index) == expected;
      }

      private void expect(
      char expected
      ){
        skipWhitespace();
        if(isEnd() || text.charAt(index) != expected){
          throw new IllegalArgumentException(
            "Expected '" + expected + "' at position " + index
          );
        }
        index++;
      }
    }
  }
}