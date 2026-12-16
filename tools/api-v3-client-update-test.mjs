#!/usr/bin/env node
/** 隔离测试实际客户端更新 SQL、幂等、鉴权、路由及捆绑 JDBC 的严格提交与保存点故障。 */
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import { spawnSync } from 'node:child_process';
const ide='/Applications/Android Studio.app/Contents',home=process.env.JAVA_HOME||`${ide}/jbr/Contents/Home`;
const cp=['src/main/resources/lib/latke-core.jar',process.env.API_V3_CAFFEINE_JAR||`${ide}/lib/intellij.libraries.caffeine.jar`,process.env.API_V3_TESTNG_JAR||`${ide}/plugins/testng/lib/testng.jar`,process.env.API_V3_SQLITE_JAR||`${ide}/plugins/android/lib/sqlite-jdbc-3.51.1.0.jar`].join(path.delimiter);
const dir=fs.mkdtempSync(path.join(os.tmpdir(),'rhythm-v3-client-update-')),shims=[];
function shim(name, body) {
 const file = path.join(dir, name + '.java');
 fs.mkdirSync(path.dirname(file), { recursive: true });
 fs.writeFileSync(file, body);
 shims.push(file);
}

function method(source, signature) {
 const begin = source.indexOf(signature);
 if (begin < 0) throw Error(signature);
 let depth = 0;
 for (let i = source.indexOf('{', begin); i < source.length; i++) {
  if (source[i] === '{') depth++;
  if (source[i] === '}' && --depth === 0) return source.slice(begin, i + 1);
 }
 throw Error('Unclosed method');
}

function run(bin, args) {
 const r = spawnSync(bin, args, { stdio: 'inherit' });
 if (r.error) throw r.error;
 if (r.status !== 0) throw Error('Client update tests failed');
}
try{
 shim('org/b3log/symphony/util/Symphonys','package org.b3log.symphony.util;public class Symphonys {public static final String COOKIE_SECRET="fixture-only";public static final String[] RESERVED_USER_NAMES={};}');
 shim('org/b3log/symphony/repository/UserRepository','package org.b3log.symphony.repository;public class UserRepository extends org.b3log.latke.repository.AbstractRepository {public UserRepository(){super("user");}}');
 const tokens=fs.readFileSync('src/main/java/org/b3log/symphony/service/ApiV3TokenMgmtService.java','utf8');
 shim('org/b3log/symphony/util/SecurityMonitor','package org.b3log.symphony.util;public class SecurityMonitor {public static void markAuthenticated(org.json.JSONObject user){}}');
 shim('org/b3log/symphony/service/ApiV3TokenMgmtService',`package org.b3log.symphony.service;import org.json.JSONObject;import org.apache.commons.lang.StringUtils;import java.util.*;public class ApiV3TokenMgmtService {public JSONObject authenticatePartner(String value){throw new UnsupportedOperationException();}
 public JSONObject authenticate(String value){return null;}public record WebsiteLogin(JSONObject tokens,String actor,String family,String deviceId){}
 JSONObject activeWebsiteBinding(String actor,String family){throw new UnsupportedOperationException();}
 void tagWebsiteFamily(String actor,String family,String id,String label){throw new UnsupportedOperationException();}
 public JSONObject issueForClientInCurrentTransaction(String user,String client,String scope){throw new UnsupportedOperationException("unexpected token issuance in invalid-proof test");}${tokens.match(/public static final String WEBSITE_CLIENT = [^;]+;/)[0]}${tokens.match(/public static final String DEFAULT_SCOPES = [^;]+;/s)[0]}${tokens.match(/public static final String REGISTRABLE_SCOPES = [^;]+;/s)[0]}${method(tokens,'public static boolean hasScope(')}}`);
 shim('org/b3log/symphony/processor/ApiV3Processor','package org.b3log.symphony.processor;public class ApiV3Processor {public static final String IDENTITY="apiV3Identity";public static String requestId(org.b3log.latke.http.RequestContext c){return "fixture-primary";}public static void success(org.b3log.latke.http.RequestContext c,Object data){c.attr("test.status",200);c.attr("test.data",data);}public static void error(org.b3log.latke.http.RequestContext c,int status,String code,String msg){c.attr("test.status",status);c.attr("test.code",code);c.attr("test.message",msg);}}');
 shim('org/b3log/symphony/service/ApiV3RealtimeTargetService','package org.b3log.symphony.service;public class ApiV3RealtimeTargetService {public boolean articleVisible(String actor,String articleId){throw new UnsupportedOperationException("article permissions outside disable fixture");}}');
 // 本套件提供现有的可信 Cookie 证明适配器，凭据版本与密码签发由安全套件覆盖。
 shim('org/b3log/symphony/util/AccountCredentialVersions','package org.b3log.symphony.util;public class AccountCredentialVersions {public static Object issuance(String actor,String password){return new Object();}}');
 const real=['util/ApiV3WebsiteOAuth','util/WebsiteDevice','model/ApiV3AppLoginRequest','repository/ApiV3AppLoginRequestRepository','model/UserExt','model/Role','model/ApiV3Request','model/ApiV3Client','model/ApiV3ClientRedirect','model/ApiV3Token','model/ApiV3SocketTicket','repository/ApiV3SocketTicketRepository','service/ApiV3SocketTicketService','repository/ApiV3ClientRepository','repository/ApiV3ClientRedirectRepository','repository/ApiV3TokenRepository','repository/ApiV3RequestRepository','util/ApiV3Requests','util/ApiV3Exception','util/ApiV3WriteInputs','util/ApiV3Json','util/ApiV3TokenUtil','util/ApiV3MutationStore','util/ApiV3Transactions','util/ApiV3TransactionSavepoint','util/ApiV3TransactionStatements','util/ApiV3OAuthCallbacks','util/ApiV3OAuthRedirects','util/ApiV3ClientManagementInputs','util/ApiV3ClientManagementDto','service/ApiV3IdempotencyMgmtService','service/ApiV3ClientRegistrationService','service/ApiV3ClientManagementService','processor/ApiV3ClientManagementProcessor','model/ApiV3AuthorizationCode','model/ApiV3AuthorizationRequest','repository/ApiV3AuthorizationCodeRepository','repository/ApiV3AuthorizationRequestRepository','service/ApiV3AuthorizationCodeService','service/ApiV3AuthorizationRequestService','util/ApiV3Pkce','service/ApiV3ClientUpdateService','processor/ApiV3ClientUpdateProcessor','processor/middleware/ApiV3AuthMidware','processor/middleware/ApiV3WriteMidware'];
 run(path.join(home,'bin','javac'),['--release','25', 'src/main/java/org/b3log/latke/http/ApiV3GameSaveRawBody.java','-proc:none','-cp',cp,'-d',dir,...shims,...real.map(s=>'src/main/java/org/b3log/symphony/'+s+'.java'),'src/test/java/org/b3log/symphony/processor/ApiV3ClientManagementTest.java','src/test/java/org/b3log/symphony/processor/ApiV3ClientUpdateTest.java']);
 run(path.join(home,'bin','java'),['-cp',[dir,cp].join(path.delimiter),'org.b3log.symphony.processor.ApiV3ClientUpdateTest']);
} finally {
 fs.rmSync(dir, { recursive: true, force: true });
}
