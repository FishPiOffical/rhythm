#!/usr/bin/env node
/** 隔离验证排行榜协议，无需启动服务、访问上游或查询数据库。
 * 未使用默认 IDE 安装时，请配置 Java 25 的 JAVA_HOME 和 API_V3_TESTNG_JAR。
 */
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
const ide = '/Applications/Android Studio.app/Contents';
const home = process.env.JAVA_HOME || `${ide}/jbr/Contents/Home`;
const testng = process.env.API_V3_TESTNG_JAR || `${ide}/plugins/testng/lib/testng.jar`;
const suffix = process.platform === 'win32' ? '.exe' : '';
const java = path.join(home, 'bin', `java${suffix}`);
const javac = path.join(home, 'bin', `javac${suffix}`);
const latke = 'src/main/resources/lib/latke-core.jar';
for (const file of [java, javac, testng, latke]) if (!fs.existsSync(file)) throw new Error('Configure Java 25, TestNG paths');
const sources = ['model/Link', 'model/FishGame', 'model/FishGameVote', 'model/Milestone', 'util/ApiV3Exception', 'util/ApiV3CommunityDto', 'util/ApiV3RankingDto', 'util/ApiV3PetRules', 'util/ApiV3PetStories', 'util/ApiV3PetActivities',
  'util/ApiV3PetAdvancedCourses', 'util/ApiV3PetExploration', 'util/ApiV3PetWork', 'util/GameWalletRules'];
const work = fs.mkdtempSync(path.join(os.tmpdir(), 'rhythm-v3-ranking-test-'));
function run(command, args) {
  const result = spawnSync(command, args, { stdio: 'inherit' });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error('Ranking tests failed');
}
try {
  const classes = path.join(work, 'classes');
  const cp = [latke, testng].join(path.delimiter);
  run(javac, ['--release', '25', '-proc:none', '-cp', cp, '-d', classes,
    ...sources.map(name => `src/main/java/org/b3log/symphony/${name}.java`),
    'src/test/java/org/b3log/symphony/util/ApiV3RankingDtoTest.java']);
  run(java, ['-cp', [classes, cp].join(path.delimiter), 'org.b3log.symphony.util.ApiV3RankingDtoTest']);
} finally { fs.rmSync(work, { recursive: true, force: true }); }
