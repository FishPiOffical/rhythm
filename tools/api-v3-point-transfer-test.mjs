#!/usr/bin/env node
/** 在临时 SQLite 中验证真实转账、手续费、通知、回执 SQL 和严格 JDBC，传输与缓存使用适配器。 */
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import {spawnSync} from 'node:child_process';
const ide='/Applications/Android Studio.app/Contents',home=process.env.JAVA_HOME||`${ide}/jbr/Contents/Home`;
const jsoup=process.env.API_V3_JSOUP_JAR||path.join(os.homedir(),'.m2/repository/org/jsoup/jsoup/1.21.1/jsoup-1.21.1.jar');
if(!fs.existsSync(jsoup))throw Error('Set API_V3_JSOUP_JAR to the jsoup 1.21.1 dependency declared in pom.xml');
const cp=[process.env.API_V3_TEST_CLASSPATH || 'target/classes',jsoup,'src/main/resources/lib/latke-core.jar',process.env.API_V3_CAFFEINE_JAR||`${ide}/lib/intellij.libraries.caffeine.jar`,process.env.API_V3_TESTNG_JAR||`${ide}/plugins/testng/lib/testng.jar`,process.env.API_V3_SQLITE_JAR||`${ide}/plugins/android/lib/sqlite-jdbc-3.51.1.0.jar`].join(path.delimiter);
const dir=fs.mkdtempSync(path.join(os.tmpdir(),'rhythm-v3-point-transfer-')),shims=[];
function shim(name, body) {
  const file = path.join(dir, name + '.java');
  fs.mkdirSync(path.dirname(file), {recursive: true});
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
  const r = spawnSync(bin, args, {stdio: 'inherit'});
  if (r.error) throw r.error;
  if (r.status !== 0) throw Error('Point transfer tests failed');
}
try{
 const point=fs.readFileSync('src/main/java/org/b3log/symphony/model/Pointtransfer.java','utf8');
 shim('org/b3log/symphony/util/Symphonys','package org.b3log.symphony.util;public class Symphonys {public static final String[] RESERVED_USER_NAMES={};public static final long INVITECODE_EXPIRED=259200000L;'+[...new Set([...point.matchAll(/Symphonys\.(POINT_[A-Z_]+)/g)].map(m=>m[1]))].map(k=>'public static final int '+k+'='+(k==='POINT_BUY_INVITECODE'?100:0)+';').join('')+'}');
 shim('org/b3log/symphony/repository/UserRepository','package org.b3log.symphony.repository;import org.b3log.latke.repository.AbstractRepository;import org.b3log.latke.repository.RepositoryException;public class UserRepository extends AbstractRepository {public UserRepository(){super("user");}public void updateColumnsInCurrentTransaction(String id,org.json.JSONObject data)throws RepositoryException{throw new UnsupportedOperationException();}public org.json.JSONObject getForUpdate(String id)throws RepositoryException{throw new UnsupportedOperationException();}public org.json.JSONObject getByName(String name)throws RepositoryException{throw new UnsupportedOperationException();}}');
 shim('org/b3log/symphony/repository/PointtransferRedcRepository','package org.b3log.symphony.repository;import org.b3log.latke.repository.AbstractRepository;public class PointtransferRedcRepository extends AbstractRepository {public PointtransferRedcRepository(){super("pointtransfer_redc");}public static void addRecordAsync(String user,String raw){throw new AssertionError("unexpected legacy async indexing");}}');
 const tokens=fs.readFileSync('src/main/java/org/b3log/symphony/service/ApiV3TokenMgmtService.java','utf8');
 shim('org/b3log/symphony/service/ApiV3TokenMgmtService',`package org.b3log.symphony.service;import org.json.JSONObject;import org.apache.commons.lang.StringUtils;import java.util.*;public class ApiV3TokenMgmtService {public JSONObject authenticate(String value){return null;}public JSONObject authenticatePartner(String value){return null;}${method(tokens,'public static boolean hasScope(')}}`);
 shim('org/b3log/symphony/processor/ApiV3Processor','package org.b3log.symphony.processor;public class ApiV3Processor {public static final String IDENTITY="apiV3Identity";public static String requestId(org.b3log.latke.http.RequestContext c){return "fixture-point-transfer";}public static void success(org.b3log.latke.http.RequestContext c,Object data){c.attr("test.status",200);c.attr("test.data",data);}public static void error(org.b3log.latke.http.RequestContext c,int status,String code,String msg){c.attr("test.status",status);c.attr("test.code",code);c.attr("test.message",msg);}}');
 shim('org/b3log/symphony/processor/ProfessionPrimaryRouteBindings','package org.b3log.symphony.processor;public class ProfessionPrimaryRouteBindings {public static void register(ApiV3ProfessionPrimaryProcessor p,org.b3log.symphony.processor.middleware.ApiV3AuthMidware a,org.b3log.symphony.processor.middleware.ApiV3WriteMidware w){}}');
 shim('org/b3log/symphony/util/SecurityMonitor', 'package org.b3log.symphony.util;public class SecurityMonitor {public static void markAuthenticated(org.json.JSONObject user){}}');
 // 本测试只通过下方提取的转账路由启动 Dispatcher，其他注册入口不能执行。
 for (const name of ['ApiV3PointRewardsProcessor', 'ApiV3LongArticleProgressProcessor']) {
   const source = fs.readFileSync('src/main/java/org/b3log/symphony/processor/' + name + '.java', 'utf8');
   if (!source.includes('public static void register()')) throw Error('Review ' + name + ' registration');
   shim('org/b3log/symphony/processor/' + name, `package org.b3log.symphony.processor;public class ${name}{public static void register(){throw new UnsupportedOperationException();}}`);
 }
 const routes=fs.readFileSync('src/main/java/org/b3log/symphony/processor/ApiV3PointTransferProcessor.java','utf8').split('\n').filter(line=>line.includes('Dispatcher.post('));
 if(routes.length!==1||!routes[0].includes('auth::activityWrite, writes::handle'))throw Error('Review point transfer route gates');
 shim('org/b3log/symphony/processor/PointTransferRouteBindings',`package org.b3log.symphony.processor;import org.b3log.latke.http.Dispatcher;import org.b3log.symphony.processor.middleware.*;public class PointTransferRouteBindings {public static void register(ApiV3PointTransferProcessor p,ApiV3AuthMidware auth,ApiV3WriteMidware writes){${routes.join('\n')}}}`);
 shim('org/b3log/symphony/cache/OptionCache','package org.b3log.symphony.cache;public class OptionCache {public void removeOption(String id){}public org.json.JSONObject getOption(String id){throw new AssertionError("cached option forbidden");}public void putOption(org.json.JSONObject value){throw new AssertionError("cached option forbidden");}}');
 shim('org/b3log/symphony/service/NotificationMgmtService','package org.b3log.symphony.service;public class NotificationMgmtService {public void publishRefreshNotification(String id){}}');
 const real=['model/UserExt','model/Role','model/Common','model/Notification','model/Profession','model/UserProfessionPrivacy','model/ApiV3Request','model/Pointtransfer','model/PointtransferSource','repository/ProfessionRepository','repository/UserProfessionPrivacyRepository','repository/ApiV3RequestRepository','repository/PointtransferRepository','util/ApiV3Requests','util/ApiV3Exception','util/ApiV3WriteInputs','util/ApiV3Json','util/ApiV3TokenUtil','util/ApiV3MutationStore','util/ApiV3Transactions','util/ApiV3TransactionSavepoint','util/ApiV3TransactionStatements','util/AccountPairLocks','util/ArticlePublicationCaches','service/ApiV3IdempotencyMgmtService','service/ApiV3ProfessionPrimaryService','processor/ApiV3ProfessionPrimaryProcessor','service/PointtransferMgmtService','service/ApiV3PointTransferService','processor/ApiV3PointTransferProcessor','util/ApiV3PointTransferInputs','model/Membership','repository/MembershipRepository','model/ApiV3NotificationRevision','repository/ApiV3RevisionRepository','repository/ApiV3NotificationRevisionRepository','repository/NotificationRepository','util/ApiV3NotificationTypes','util/ContentNotificationReferences','model/Reward','processor/middleware/ApiV3AuthMidware','processor/middleware/ApiV3WriteMidware'];
 run(path.join(home,'bin','javac'),['--release','25', 'src/main/java/org/b3log/latke/http/ApiV3GameSaveRawBody.java','-proc:none','-cp',cp,'-d',dir,...shims,...real.map(s=>'src/main/java/org/b3log/symphony/'+s+'.java'),]);
 if (process.env.API_V3_TEST_CLASSPATH) {
   // 事务测试使用工程真实类，不能将上面的路由编译替身放入运行时类路径。
   run(path.join(home, 'bin', 'java'), ['-cp', process.env.API_V3_TEST_CLASSPATH, 'org.b3log.symphony.service.CommunityFundTest']);
   run(path.join(home, 'bin', 'java'), ['-cp', process.env.API_V3_TEST_CLASSPATH, 'org.b3log.symphony.service.ApiV3LimitedShopTest']);
 }
}finally{fs.rmSync(dir,{recursive:true,force:true});}
