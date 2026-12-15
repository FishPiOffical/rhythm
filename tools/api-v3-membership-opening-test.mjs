#!/usr/bin/env node
// 基于工程依赖，在临时目录编译并运行会员开通、积分主账和幂等事务的 SQLite 验证。
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { spawnSync } from 'node:child_process'

const dependencies = process.env.API_V3_TEST_CLASSPATH
if (!dependencies) throw Error('请通过 API_V3_TEST_CLASSPATH 提供编译输出和工程依赖（含 SQLite、TestNG）')
const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'rhythm-v3-membership-opening-'))
function run(name, args) {
  const command = process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, 'bin', name) : name
  const result = spawnSync(command, args, { stdio: 'inherit', timeout: 60000 })
  if (result.error) throw result.error
  if (result.status !== 0) throw Error(name + ' 会员开通测试失败')
}
try {
  const files = [
    'processor/ApiV3MembershipOpeningProcessor', 'service/ApiV3MembershipOpeningService',
    'service/PointtransferMgmtService', 'service/ApiV3IdempotencyMgmtService',
    'util/ApiV3MembershipConfiguration', 'util/ApiV3MembershipTrial', 'util/ApiV3MembershipOpeningInputs',
    'util/ApiV3MembershipDto', 'util/ApiV3WriteInputs',
  ].map(name => 'src/main/java/org/b3log/symphony/' + name + '.java')
  const tests = ['ApiV3SecurityTest', 'ApiV3IdentityApplicationTest', 'ApiV3QqSettingsTest', 'ApiV3MembershipOpeningTest']
  run('javac', ['--release', '25', '-proc:none', '-encoding', 'UTF-8', '-cp', dependencies, '-d', dir,
    ...files, ...tests.map(name => 'src/test/java/org/b3log/symphony/service/' + name + '.java')])
  run('java', ['-cp', dir + path.delimiter + dependencies, 'org.b3log.symphony.service.ApiV3MembershipOpeningTest'])
} finally { fs.rmSync(dir, { recursive: true, force: true }) }
