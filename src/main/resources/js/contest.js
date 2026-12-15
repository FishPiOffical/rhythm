/*
 * Rhythm - A modern community (forum/BBS/SNS/blog) platform written in Java.
 * Modified version from Symphony, Thanks Symphony :)
 * Copyright (C) 2012-present, b3log.org
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
;(() => {
  'use strict'

  const root = document.getElementById('contest')
  const view = document.getElementById('contest-view')
  const notice = document.getElementById('contest-notice')
  const dialog = document.getElementById('contest-dialog')
  const dialogBody = document.getElementById('contest-dialog-body')
  const admin = root.dataset.admin === 'true'
  const base = Label.servePath || ''
  const api = base + (admin ? '/api/admin/contests' : '/api/contests')
  const userApi = base + '/api/contests'
  const params = new URLSearchParams(location.search)
  const id = params.get('id')
  const page = Math.max(1, Number.parseInt(params.get('p'), 10) || 1)
  const phases = {ALL: '全部活动', SUBMIT: '征集中', REVIEW: '待开票', VOTING: '投票中', VERIFY: '复核中', PUBLISHED: '已揭榜'}
  const formats = {TEXT: '文字', IMAGE: '图片', MIXED: '图文', OPTION: '选项'}
  const sections = {entries: '作品审核', ballots: '选票复核', audit: '操作记录'}
  const phase = Object.hasOwn(phases, params.get('phase')) ? params.get('phase') : 'ALL'
  const section = Object.hasOwn(sections, params.get('section')) ? params.get('section') : 'entries'
  // 活动详情与发布表单有自己的返回入口，避免双层导航占据手机首屏。
  const creating = !id && admin && params.get('new') === '1'
  if (id || creating) root.querySelector('.ct-head').hidden = true
  let data
  let writing = false
  let uploading = false
  let previousRequest
  let saveProgress

  function safe (s) {
    return String(s ?? '').replace(/[&<>"']/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'})[c])
  }

  function date (ms) {
    return new Date(ms).toLocaleString('zh-CN', {dateStyle: 'medium', timeStyle: 'short', hour12: false})
  }

  function message (text, error = false) {
    notice.className = error ? 'ct-error' : 'ct-success'
    notice.textContent = text
    notice.hidden = !text
    if (text) notice.scrollIntoView({block: 'nearest'})
  }

  function button (action, label, primary = false, index = '') {
    return `<button type="button" class="ct-button${primary ? ' ct-primary' : ''}" data-action="${action}" data-index="${index}">${label}</button>`
  }

  function modal (title, html) {
    saveProgress = null
    document.getElementById('contest-dialog-title').textContent = title
    dialogBody.innerHTML = html
    dialog.showModal()
    dialogBody.scrollTop = 0
  }

  function url (args) {
    return '?' + safe(new URLSearchParams(args))
  }

  function tabs (values, chosen, target) {
    return `<nav class="ct-tabs">${Object.entries(values).map(([value, name]) =>
      `<a href="${url(target(value))}" ${chosen === value ? 'aria-current="page"' : ''}>${name}</a>`).join('')}</nav>`
  }

  function pager (pagination, args) {
    const {p, pageCount} = pagination
    if (pageCount <= 1) return ''
    return `<nav class="ct-pager" aria-label="翻页">
      ${p > 1 ? `<a href="${url({...args, p: p - 1})}">← 上一页</a>` : ''}
      <span>${safe(p)} / ${safe(pageCount)}</span>
      ${p < pageCount ? `<a href="${url({...args, p: p + 1})}">下一页 →</a>` : ''}
    </nav>`
  }

  async function readResponse (response) {
    if (response.redirected || !response.headers.get('Content-Type')?.includes('json')) {
      throw new Error('会话失效或需要验证，请刷新页面后重试。')
    }
    const body = await response.json()
    if (!response.ok || body.code !== 0) throw new Error(body.msg || body.error?.message || '操作未完成，请刷新后重试。')
    return body.data
  }

  function get (target) {
    return fetch(target, {credentials: 'same-origin', cache: 'no-store'}).then(readResponse)
  }

  async function post (path, input, done) {
    if (writing || uploading) return
    if (!Label.csrfToken) throw new Error('会话已失效，请刷新页面。')
    const body = JSON.stringify(input)
    // 网络中断后重试原操作复用同一请求键，防止重复创建或改票。
    if (!previousRequest || previousRequest.body !== body || previousRequest.path !== path) {
      const key = Array.from(crypto.getRandomValues(new Uint8Array(16)), n => n.toString(16).padStart(2, '0')).join('')
      previousRequest = {path, body, key}
    }
    writing = true
    message('正在提交…')
    view.inert = true
    try {
      const result = await fetch(api + path, {
        method: 'POST',
        credentials: 'same-origin',
        headers: {'Content-Type': 'application/json', csrfToken: Label.csrfToken, 'Idempotency-Key': previousRequest.key},
        body
      }).then(readResponse)
      previousRequest = null
      if (!id) {
        location.assign(url({id: result.id}))
        return
      }
      try {
        await load()
      } catch {
        view.innerHTML = '<p class="ct-message"><a href="' + safe(location.search) + '">重新读取活动</a></p>'
        throw new Error('已保存，但未能读取最新内容，请刷新页面。')
      }
      message(typeof done === 'function' ? done(result) : done)
    } finally {
      writing = false
      view.inert = false
    }
  }

  // 仅使用预定义的图形，正文和标题仍按纯文本输出。
  const icons = {
    clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
    arrow: '<path d="M4 12h16m-6-6 6 6-6 6"/>',
    back: '<path d="M20 12H4m7 7-7-7 7-7"/>',
    guide: '<path d="M12 6Q7 3 2 5v14q5-2 10 1 5-3 10-1V5q-5-2-10 1v14"/>',
    share: '<path d="m10 13 4-4m-6 1 4-4a5 5 0 0 1 7 7l-3 3M8 8l-3 3a5 5 0 0 0 7 7l4-4"/>',
    gift: '<path d="M4 11v10h16V11M2 7h20v4H2zM12 7v14M12 7C2 7 6-3 12 7c10 0 6-10 0 0Z"/>',
    check: '<path d="m4 12 5 5L20 6"/>',
    people: '<circle cx="10" cy="8" r="4"/><path d="M2 21a8 8 0 0 1 16 0M17 5q6 4 0 7m1 3q4 1 4 6"/>',
    grid: '<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/>',
    list: '<path d="M8 5h13M8 12h13M8 19h13M3 5h.5M3 12h.5M3 19h.5"/>',
    upload: '<path d="M12 16V3m-6 6 6-6 6 6M4 15v5h16v-5"/>'
  }

  function icon (name) {
    return `<svg viewBox="0 0 24 24" aria-hidden="true">${icons[name]}</svg>`
  }

  function status (c) {
    return `<span class="ct-phase ct-${safe(c.phase)}">${phases[c.phase]}${c.extended ? ' · 已延期' : ''}</span>
      <span class="ct-kind">${c.format === 'OPTION' ? '选项投票' : formats[c.format] + '征集'}</span>`
  }

  function deadline (c) {
    const time = {SUBMIT: c.submitUntil, REVIEW: c.voteFrom}[c.phase] || c.voteUntil
    const label = {SUBMIT: '投稿截止', REVIEW: '开始投票', VOTING: '投票截止'}[c.phase] || '投票结束'
    const d = new Date(time)
    const pad = n => String(n).padStart(2, '0')
    const year = d.getFullYear() === new Date().getFullYear() ? '' : d.getFullYear() + '/'
    return `<time datetime="${d.toISOString()}" title="${date(time)}">${icon('clock')}${year}${pad(d.getMonth() + 1)}/${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())} ${label}</time>`
  }

  function cover (format) {
    return `<span class="ct-cover ct-art-${safe(format)}" aria-hidden="true"></span>`
  }

  function activity (c) {
    const action = admin ? '管理活动' : {SUBMIT: '去投稿', VOTING: '去投票', PUBLISHED: '看结果'}[c.phase] || '看详情'
    return `<a class="ct-event" href="${url({id: c.id})}">
      ${cover(c.format)}
      <div class="ct-meta">${status(c)}</div>
      <h2>${safe(c.title)}</h2>
      <p class="ct-summary">${safe(c.description)}</p>
      <div class="ct-event-foot">${deadline(c)}<strong>${action}${icon('arrow')}</strong></div>
    </a>`
  }

  function renderList ({list, pagination}) {
    const headline = admin
      ? '<h1>评选管理</h1>'
      : `<div class="ct-hero">
          <h1>鱼派<span>评选</span></h1>
          <p>参加社区征集，<span>为喜欢的作品投票。</span></p>
          ${button('guide', icon('guide') + '参与指南')}
        </div>`
    const layouts = `<div class="ct-layout" role="group" aria-label="活动排列方式">
      <button type="button" data-action="grid" aria-label="双列展示" aria-pressed="true">${icon('grid')}</button>
      <button type="button" data-action="list" aria-label="列表展示" aria-pressed="false">${icon('list')}</button>
    </div>`
    return headline + `<div class="ct-filter">
        ${tabs(phases, phase, selected => ({phase: selected}))}
        <span class="ct-total">共 ${safe(pagination.total)} 场</span>
        ${list.length > 1 ? layouts : ''}
      </div>` +
      (list.length ? `<div class="ct-events">${list.map(activity).join('')}</div>` :
        `<div class="ct-empty">${cover('OPTION')}
          <h2>${phase === 'ALL' ? '还没有评选活动' : '暂时没有' + phases[phase] + '的活动'}</h2>
          ${phase !== 'ALL' ? '<a href="?phase=ALL">查看全部活动</a>' : admin ? '<a href="?new=1">发起第一场评选</a>' : '<p>有新活动时，来这里投稿或投票吧。</p>'}</div>`) +
      pager(pagination, {phase})
  }

  function guide () {
    modal('参与指南', `<ol class="ct-guide">
      <li><h3>挑一场活动</h3><p>“征集中”可以投稿，“投票中”可以领票。每场活动的资格和截止时间都写在详情里。</p></li>
      <li><h3>匿名投稿</h3><p>每场可以提交一件作品。请去掉署名、水印和联系方式。截稿前可以修改，修改后需要重新审核。</p></li>
      <li><h3>投出你的一票</h3><p>作品评选会避开你的投稿，领到的作品和顺序固定。普通投票会展示全部选项。截止前可以改票或弃权。</p></li>
      <li><h3>回来看看结果</h3><p>复核结束后，在“已揭榜”查看结果。选票若被作废，可以在揭榜前回到活动页申诉一次。</p></li>
    </ol>`)
  }

  function overview (c) {
    const milestones = [
      c.submitUntil ? ['投稿截止', c.submitUntil] : null,
      ['开始投票', c.voteFrom], ['投票截止', c.voteUntil]
    ].filter(Boolean)
    return `<div class="ct-row ct-backline"><a href="?phase=ALL">${icon('back')}${admin ? '评选管理' : '鱼派评选'}</a>
      ${admin ? `<a href="${safe(base)}/vote?id=${id}">查看活动页 ${icon('arrow')}</a>` : button('share', icon('share') + '复制活动链接')}</div>
      <section class="ct-details">
        <div class="ct-intro">
          ${cover(c.format)}
          <div class="ct-meta">${status(c)}</div>
          <h1>${safe(c.title)}</h1>
          <p class="ct-content">${safe(c.description)}</p>
          ${c.award ? `<p class="ct-award">${icon('gift')}${safe(c.award)}</p>` : ''}
        </div>
        <div class="ct-facts">${deadline(c)}
          <details><summary>日程与评选规则</summary>
            <dl class="ct-timeline">${milestones.map(([name, time]) => `<div><dt>${name}</dt><dd>${date(time)}</dd></div>`).join('')}</dl>
            ${c.award ? `<p>奖励前 ${c.winners} 名，同分并列，零支持不授奖。</p>` : ''}
            <p>${c.format === 'OPTION' ? '每人看到全部选项，顺序随机。' : `每张选票分配 ${c.groupSize} 件匿名作品，自动回避本人作品，刷新不换组。`}
            最多选 ${c.maxChoices} 项，也可整票弃权。截止前可以更改，以最后一次提交为准。</p>
            <p>公告时确定投票资格，注册满 ${c.accountDays} 天，公告前 30 天活跃满 ${c.activeDays} 天。请勿指定作品拉票、互投或有偿投票。</p>
            <p>支持率为支持票数除以有效参评次数，弃权不计入。每项至少需要 ${c.minReviews} 次有效参评。
            ${c.extensionDays ? `能组成选票但样本不足时，首次结算延期 ${c.extensionDays} 天。` : ''}最终样本不足则仅展示，不排名、不授奖。</p>
          </details>
        </div>
      </section>`
  }

  // 韵图的个性地址带有上传者别名，预览、选票与投稿统一使用无署名的文件地址。
  function canonicalImage (value) {
    if (typeof value !== 'string') return ''
    const match = /^https:\/\/file\.fishpi\.cn\/(?:f|[a-z0-9][a-z0-9-]{1,63}\/files)\/(\d{4}\/\d{2}\/\d{2}\/[1-9]\d{0,17}\.(?:png|gif|jpg|jpeg|webp))$/.exec(value)
    return match ? 'https://file.fishpi.cn/f/' + match[1] : ''
  }

  function picture (entry) {
    const url = canonicalImage(entry.imageUrl)
    if (!url) return ''
    return `<img class="ct-image" loading="lazy" referrerpolicy="no-referrer" src="${safe(url)}" alt="${safe(entry.title)}">`
  }

  function gallery (entry) {
    if (!canonicalImage(entry.imageUrl)) return ''
    return `<div class="ct-proof">${picture(entry)}
      <div class="ct-swatches"><span>${picture(entry)}浅色背景</span><span>${picture(entry)}深色背景</span></div></div>`
  }

  function entryForm (c, entry) {
    const prompt = {TEXT: '正文', IMAGE: '作品介绍（可选）', MIXED: '正文与创作说明'}
    return `<form id="ct-entry" class="ct-form">
      <h2>${entry ? '修改投稿' : '提交作品'}</h2>
      <p>每人一件。审核通过后会在开票前匿名展示，修改后需重新审核，揭榜后展示作者。请去掉署名、水印和联系方式。</p>
      <label>作品名称<input name="title" maxlength="80" value="${safe(entry?.title)}" required></label>
      ${c.format === 'TEXT' ? '' : `<div class="ct-file">
        <label class="ct-file-label">${icon('upload')}上传作品图片<input type="file" accept="image/jpeg,image/png,image/gif" name="file"></label>
        <span role="status" id="ct-upload-state">支持 JPG、PNG、GIF</span>
        <input type="hidden" name="imageUrl" value="${safe(canonicalImage(entry?.imageUrl))}">
        <div id="ct-preview">${entry ? gallery(entry) : ''}</div>
      </div>`}
      <label>${prompt[c.format]}<textarea rows="${c.format === 'IMAGE' ? 4 : 12}" name="content" maxlength="12000"
        placeholder="纯文本，最多 12000 字" ${c.format === 'IMAGE' ? '' : 'required'}>${safe(entry?.content)}</textarea></label>
      <button class="ct-button ct-primary">${entry ? '保存并重新送审' : '提交审核'}</button>
    </form>`
  }

  async function uploadImage (field) {
    const file = field.files[0]
    if (!file) return
    const form = field.form
    const state = form.querySelector('#ct-upload-state')
    const preview = form.querySelector('#ct-preview')
    form.elements.imageUrl.value = ''
    preview.replaceChildren()
    field.disabled = uploading = true
    form.querySelector('button').disabled = true
    state.textContent = '正在上传…'
    try {
      if (!['image/jpeg', 'image/png', 'image/gif'].includes(file.type) || !/\.(jpe?g|gif|png)$/i.test(file.name)) {
        throw new Error('请选择 JPG、PNG 或 GIF 文件。')
      }
      if (Label.imgMaxSize > 0 && file.size > Label.imgMaxSize) throw new Error('文件过大，请压缩后重试。')
      const body = new FormData()
      body.append('file[]', file)
      const result = await fetch(base + '/upload', {method: 'POST', credentials: 'same-origin', body}).then(readResponse)
      const imageUrl = canonicalImage(Object.values(result.succMap || {})[0])
      if (!imageUrl) throw new Error('图片地址不可用，请重新上传。')
      form.elements.imageUrl.value = imageUrl
      preview.innerHTML = gallery({imageUrl, title: '作品预览'})
      state.textContent = '已上传'
    } catch (error) {
      state.textContent = error.message || '上传失败，请重试。'
      field.value = ''
    } finally {
      field.disabled = uploading = false
      form.querySelector('button').disabled = false
    }
  }

  function snippet (entry, index, selection = '') {
    const image = picture(entry)
    const read = entry.content || image ? button('read', (entry.content ? '阅读全文' : '查看大图') + icon('arrow'), false, index) : ''
    return `${image ? `<button type="button" class="ct-preview" data-action="read" data-index="${index}" aria-label="查看作品 ${safe(entry.title)}">${image}</button>` : ''}
      <h3>${safe(entry.title)}</h3>
      ${entry.content ? `<p class="ct-summary">${safe(entry.content)}</p>` : ''}
      ${selection ? `<div class="ct-select-row">${read}${selection}</div>` : read}`
  }

  function showEntry (index) {
    const entry = (admin ? data.list : data.results?.items || data.ballot?.items || data.showcase)[index]
    modal(entry.title, `${gallery(entry)}<div class="ct-content">${safe(entry.content)}</div>`)
    if (admin || !data.ballot?.items || !entry.content) return
    // 只在本机记阅读位置，不保存作品内容和投票选择。
    const bookmark = ['contest', Label.currentUserName, id, index].join(':')
    try {
      dialogBody.scrollTop = Number(localStorage.getItem(bookmark) || 0)
    } catch { /* 浏览器禁用存储时仍可阅读。 */ }
    // 必须在弹窗关闭前读取，隐藏后浏览器可能将 scrollTop 视为 0。
    saveProgress = () => {
      try {
        localStorage.setItem(bookmark, String(dialogBody.scrollTop))
      } catch { /* 隐私模式允许不保存进度。 */ }
    }
  }

  function ballotPanel (c, ballot) {
    if (ballot?.status === 'VOID') {
      return `<section class="ct-message"><h3>选票已作废</h3><p>${safe(ballot.reason)}</p>
        ${ballot.appeal ? `<p>我的申诉 · ${safe(ballot.appeal)}（${ballot.appealResolved ? '已处理' : '待复核'}）</p>` :
          c.phase !== 'PUBLISHED' ? button('appeal', '提交申诉') : ''}</section>`
    }
    if (c.phase === 'VERIFY') return '<p class="ct-message">投票已截止，正在复核选票。揭榜后可在这里查看结果。</p>'
    if (c.phase !== 'VOTING') return ''
    if (!data.eligible) return '<p class="ct-message">公告时未满足本次投票资格，揭榜后可查看结果。</p>'
    if (!ballot) return `<section class="ct-draw">
      ${cover(c.format)}
      <div><h2>${c.format === 'OPTION' ? '选出你的答案' : '领取你的匿名选票'}</h2>
      <p>共 ${c.groupSize} 项，最多选 ${c.maxChoices} 项。领取后分组固定，截止前可改票或弃权。</p></div>
      ${button('draw', '领取选票' + icon('arrow'), true)}</section>`
    const note = {DRAWN: '已领取选票', VOTED: '选票已提交', ABSTAIN: '已弃权'}[ballot.status]
    const cards = ballot.items.map((entry, index) => {
      const option = c.format === 'OPTION'
      const title = safe(entry.title)
      // 序号只表示本人选票中的位置，不作为可分享的作品编号。
      const selection = `<label>
          <input type="${c.maxChoices === 1 ? 'radio' : 'checkbox'}" name="choice" value="${index}"
            aria-label="选择第 ${index + 1} 项 ${title}" ${ballot.choices.includes(index) ? 'checked' : ''}>
          ${option ? `<b>${title}</b>` : ''}<span>选择此项</span>
        </label>`
      return `<article class="ct-choice">${option ? selection : snippet(entry, index, selection)}</article>`
    }).join('')
    return `<form id="ct-ballot">
      <div class="ct-row ct-section"><h2>${note}</h2><span>最多选 ${c.maxChoices} 项 · 截止前可修改</span></div>
      <div class="ct-grid ct-grid-${safe(c.format)}" role="group" aria-label="选票">${cards}</div>
      <div class="ct-row ct-dock">
        <strong id="ct-counter" role="status"></strong><div class="ct-actions">
          ${button('abstain', '弃权')}<button class="ct-button ct-primary" id="ct-submit">${ballot.status === 'DRAWN' ? '提交选票' : '更新选票'}</button>
        </div>
      </div>
    </form>`
  }

  function updateCounter () {
    const form = view.querySelector('#ct-ballot')
    if (!form) return
    const count = form.querySelectorAll(':checked').length
    const max = data.contest.maxChoices
    form.querySelector('#ct-counter').textContent = `已选 ${count} / ${max}`
    form.querySelector('#ct-submit').disabled = !count || count > max
    form.querySelectorAll('input').forEach(input => {
      input.disabled = max > 1 && !input.checked && count >= max
      input.closest('.ct-choice').classList.toggle('ct-selected', input.checked)
      input.closest('label').querySelector('span').textContent = input.checked ? '已选择' : '选择此项'
    })
  }

  function standings ({ranked, validBallots, items}) {
    return `<div class="ct-row ct-section"><h2>本期结果</h2>
      <span>${validBallots} 张有效选票 · ${ranked ? '按支持率排序，同分并列' : '样本不足，只展示结果，不排名、不授奖'}</span></div>
      <div class="ct-grid ct-results">${items.map((entry, index) => `<article class="ct-entry">
        ${ranked ? `<div class="ct-row"><strong>第 ${entry.rank} 名</strong>${entry.winner ? `<b class="ct-award">${icon('gift')}获奖</b>` : ''}</div>` : ''}
        ${snippet(entry, index)}${entry.authorName ? `<p>作者 · ${safe(entry.authorName)}</p>` : ''}
        <div class="ct-score"><b>${entry.reviews ? (entry.supports * 100 / entry.reviews).toFixed(1) + '%' : '—'}</b>
          <span>${entry.supports} 票 / ${entry.reviews} 次有效参评</span></div>
        ${entry.reviews ? `<progress aria-label="支持率" value="${entry.supports}" max="${entry.reviews}"></progress>` : ''}
      </article>`).join('')}</div>`
  }

  function showcase (c, items) {
    if (c.format === 'OPTION' || !['SUBMIT', 'REVIEW'].includes(c.phase) || !Array.isArray(items)) return ''
    const note = items.length ? `${items.length} 件 · 匿名展示` : '作品审核通过后会显示在这里。'
    const submit = items.length && c.phase === 'SUBMIT'
      ? `<a class="ct-button" href="#ct-entry">${data.myEntry ? '我的投稿' : '我要投稿'} ↓</a>` : ''
    return `<section aria-label="作品展示">
      <div class="ct-row ct-section"><h2>作品展示</h2><span>${note}</span>${submit}</div>
      <div class="ct-grid ct-grid-${safe(c.format)}">${items.map((item, index) =>
        `<article class="ct-entry">${snippet(item, index)}</article>`).join('')}</div>
    </section>`
  }

  function renderDetail ({contest: c, myEntry, ballot, results, showcase: items}) {
    const entryState = {PENDING: '待审核', APPROVED: '审核通过', REJECTED: '未通过'}
    const status = myEntry ? `<div class="ct-message"><h3>我的投稿 · ${safe(myEntry.title)}</h3>
      <p>${entryState[myEntry.status]} ${safe(myEntry.reason)}</p></div>` : ''
    const eligibility = ['SUBMIT', 'REVIEW'].includes(c.phase)
      ? `<p>${data.eligible ? '你已获得本期投票资格。' : '本期投票资格已确定，你未满足公告时的要求。'}</p>` : ''
    const restored = ballot?.status !== 'VOID' && ballot?.appealResolved
      ? `<p class="ct-message">申诉已处理，选票已恢复。${safe(ballot.reason)}</p>` : ''
    return overview(c) + eligibility + showcase(c, items) + status + restored + (c.phase === 'SUBMIT' && c.format !== 'OPTION' ? entryForm(c, myEntry) : '') +
      (c.phase === 'REVIEW' ? `<p class="ct-message">等待开票 · 将于 ${date(c.voteFrom)} 开始投票。</p>` : '') +
      ballotPanel(c, ballot) + (results ? standings(results) : '')
  }


  function numberField (label, name, value, min, max) {
    return `<label>${label}<input type="number" name="${name}" value="${value}" min="${min}" max="${max}" required></label>`
  }

  function newContest () {
    return `<div class="ct-backline"><a href="?phase=ALL">${icon('back')}评选管理</a></div>
    <h1>发起评选</h1>
    <form id="ct-new" class="ct-form">
      <section><h2>活动信息</h2>
      <div class="ct-fields">
      <label class="ct-wide">活动名称<input name="title" maxlength="80" required placeholder="为这次评选起个名字"></label>
      <label>征集形式<select name="format">
        <option value="TEXT">文字 · 文章、命名或故事</option><option value="IMAGE">图片 · 设计、摄影或插画</option>
        <option value="MIXED">图文 · 图片与说明均必填</option><option value="OPTION">普通选项 · 由主办方提供，不征集作品</option>
      </select></label></div>
      <label>活动说明<textarea rows="3" name="description" maxlength="2000" required placeholder="写清主题、投稿要求和评审标准"></textarea></label>
      <label hidden>选项（每行一项，2–12 项）<textarea rows="5" maxlength="1000" name="options" required disabled></textarea></label>
      </section><section><h2>活动日程</h2>
      <p>使用设备的本地时间。发起后立即公告，开始投票前可审核、锁定稿件。</p>
      <div class="ct-fields">
        <label>投稿截止<input name="submitUntil" type="datetime-local" required></label>
        <label>开票时间<input name="voteFrom" type="datetime-local" required></label>
        <label>投票截止<input name="voteUntil" type="datetime-local" required></label>
      </div>
      </section><section><h2>选票规则</h2>
      <div class="ct-fields">
        ${numberField('每张选票的项目数', 'groupSize', 3, 2, 12)}
        ${numberField('每人最多选择', 'maxChoices', 1, 1, 11)}
        ${numberField('每项最低有效参评次数', 'minReviews', 30, 1, 10000)}
        ${numberField('注册满多少天', 'accountDays', 30, 0, 3650)}
        ${numberField('近 30 天至少活跃天数', 'activeDays', 5, 0, 30)}
        ${numberField('样本不足延期天数（0 为不延期）', 'extensionDays', 3, 0, 14)}
      </div>
      <p id="ct-estimate" aria-live="polite"></p>
      </section><section><h2>奖项</h2>
      <div class="ct-fields">
        ${numberField('获奖名额（同分并列）', 'winners', 1, 1, 20)}
        <label class="ct-wide">奖励说明（选填，线下发放）<input name="award" maxlength="200"></label>
      </div>
      </section><div class="ct-row ct-publish">
        <p>发布后将锁定规则和投票资格，请先核对时间与选票设置。</p>
        <button class="ct-button ct-primary">发布活动</button>
      </div>
    </form>`
  }

  function options (form) {
    return form.elements.options.value.split(/\r?\n/).map(t => t.trim()).filter(Boolean)
  }

  function refreshEstimate (form, applyPreset) {
    const el = form.elements
    const option = el.format.value === 'OPTION'
    if (applyPreset) {
      const [group, max] = {IMAGE: [6, 2], MIXED: [4, 1], TEXT: [3, 1], OPTION: [2, 1]}[el.format.value]
      el.groupSize.value = group
      el.maxChoices.value = max
    }
    for (const field of [el.groupSize, el.submitUntil, el.options]) {
      field.disabled = field === el.options ? !option : option
      field.closest('label').hidden = field.disabled
    }
    const groupSize = option ? options(form).length : Number(el.groupSize.value)
    el.maxChoices.max = Math.max(1, groupSize - 1)
    el.winners.max = option ? Math.max(1, groupSize) : 20
    const count = Number(el.minReviews.value)
    const expected = Math.ceil(30 * count / groupSize)
    form.querySelector('#ct-estimate').textContent = option
      ? `每人看到全部 ${groupSize} 个选项，至少需要 ${count} 张有效选票。`
      : `至少 ${groupSize} 件作品通过才能发票，投稿人还要回避本人作品。` +
        (Number.isFinite(expected) ? `若有 30 件作品通过，至少需要 ${expected} 张有效选票。` : '')
  }

  function creationInput (form) {
    const el = form.elements
    const input = {title: el.title.value.trim(), description: el.description.value.trim(), award: el.award.value.trim(), format: el.format.value}
    if (!input.title || !input.description) throw new Error('请填写活动名称和说明。')
    for (const name of ['groupSize', 'maxChoices', 'minReviews', 'accountDays', 'activeDays', 'extensionDays', 'winners']) {
      input[name] = Number(el[name].value)
    }
    input.voteFrom = new Date(el.voteFrom.value).getTime()
    input.voteUntil = new Date(el.voteUntil.value).getTime()
    if (input.voteFrom <= Date.now() || input.voteUntil <= input.voteFrom) throw new Error('请按先后顺序设置未来的开票和截止时间。')
    if (input.format === 'OPTION') {
      input.submitUntil = 0
      input.options = options(form)
      input.groupSize = input.options.length
      if (input.groupSize < 2 || input.groupSize > 12 || input.options.some(text => text.length > 80) ||
          new Set(input.options).size !== input.groupSize) throw new Error('请输入 2–12 条不重复的选项，每条最多 80 字。')
    } else {
      input.submitUntil = new Date(el.submitUntil.value).getTime()
      if (input.submitUntil <= Date.now() || input.submitUntil >= input.voteFrom) throw new Error('投稿截止时间应在现在和开票时间之间。')
    }
    if (input.maxChoices >= input.groupSize) throw new Error('最多可选数量应少于每张选票的项目数。')
    return input
  }

  function adminItem (item, index) {
    const c = data.contest
    if (section === 'entries') {
      const editable = c.format !== 'OPTION' && ['SUBMIT', 'REVIEW'].includes(c.phase) && item.authorName !== Label.currentUserName
      const state = {PENDING: '待审核', APPROVED: '通过', REJECTED: '驳回'}[item.status]
      return `<article class="ct-entry">
        <div class="ct-row"><span>${safe(item.authorName || '官方选项')}</span><b>${state}</b></div>
        ${snippet(item, index)}
        ${item.reason ? `<p>${safe(item.reason)}</p>` : ''}
        ${editable ? `<div class="ct-actions">
          ${item.status !== 'REJECTED' ? button('reject', '驳回', false, index) : ''}
          ${item.status !== 'APPROVED' ? button('approve', '通过', true, index) : ''}
        </div>` : ''}</article>`
    }
    if (section === 'audit') {
      const names = {CREATE: '发起评选', APPROVED: '通过投稿', REJECTED: '驳回投稿', VOID: '作废选票', APPEAL: '提交申诉', UPHOLD: '维持作废', RESTORE: '恢复选票', EXTEND: '延期', PUBLISH: '公布结果'}
      return `<article class="ct-line"><div class="ct-row"><b>${safe(item.operatorName)} · ${safe(names[item.action] || item.action)}</b><span>${date(item.at)}</span></div>
        ${item.targetId ? `<p>对象 ${safe(item.targetId)}</p>` : ''}${item.reason ? `<p>${safe(item.reason)}</p>` : ''}</article>`
    }
    const editable = ['VOTING', 'VERIFY'].includes(c.phase) && item.voterName !== Label.currentUserName
    const status = {DRAWN: '已领票', VOTED: '已投票', ABSTAIN: '已弃权', VOID: '已作废'}[item.status]
    return `<article class="ct-line"><div class="ct-row">
      <b>${safe(item.voterName)} · ${status}</b>
      ${editable ? `<div class="ct-actions">${item.status === 'VOID'
        ? button('restore', '恢复', false, index) + (item.appeal && !item.appealResolved ? button('uphold', '维持作废', false, index) : '')
        : item.status === 'VOTED' && !item.appeal ? button('void', '作废', false, index) : ''}</div>` : ''}
      </div>
      ${item.flags?.length ? `<p class="ct-award">复核提示 · ${safe(item.flags.join('、'))}</p>` : ''}
      ${item.reason ? `<p>处理原因 · ${safe(item.reason)}</p>` : ''}
      ${item.appeal ? `<p>${item.appealResolved ? '已处理' : '待处理'}申诉 · ${safe(item.appeal)}</p>` : ''}
    </article>`
  }

  function renderAdmin ({contest: c, approvedCount, eligibleCount, requiredBallots, list, pagination}) {
    return overview(c) +
      `<section class="ct-check">
        <dl class="ct-stats">
          <div><dt>${icon('people')}有资格投票</dt><dd>${eligibleCount} 人</dd></div>
          <div><dt>${icon('check')}审核通过</dt><dd>${approvedCount} 项</dd></div>
          <div><dt>${icon('guide')}至少需要有效票</dt><dd>${requiredBallots} 张</dd></div>
        </dl>
        ${approvedCount < c.groupSize ? '<p>已通过作品不足，暂时无法发票。</p>' : ''}
        ${approvedCount === c.groupSize && c.format !== 'OPTION' ? '<p>通过数量刚好够一组，入选作者回避本人后将无法领票。</p>' : ''}
        ${requiredBallots > eligibleCount ? '<p>可投票人数不足以达到最低参评次数。</p>' : ''}
        ${c.phase === 'VERIFY' ? `<p>请先复核待处理申诉。若样本不足且仍可延期，结算将自动延期一次。公布后不可再修改。</p>
          ${button('settle', '结算评选', true)}` : ''}
      </section>` +
      tabs(sections, section, name => ({id, section: name})) +
      (section === 'ballots' ? '<p>复核提示仅供参考。请核实后再处置，作废后预留 24 小时申诉时间。</p>' : '') +
      (list.length ? `<div class="${section === 'entries' ? 'ct-grid' : 'ct-lines'}">${list.map(adminItem).join('')}</div>`
        : '<p class="ct-empty">暂无记录</p>') +
      pager(pagination, {id, section})
  }

  function ask (action, index) {
    const prompts = {
      appeal: ['提交申诉', '每张作废选票只可申诉一次，请写明需要复核的情况。'],
      reject: ['驳回作品', '请告知投稿人需要修改的地方。'],
      void: ['作废选票', '请写明核实情况和作废理由，投票人可以申诉。'],
      restore: ['恢复选票', '恢复后将重新计入统计，请写明理由。'],
      uphold: ['维持作废', '请写明申诉复核的结论。']
    }
    const [title, note] = prompts[action]
    modal(title, `<form id="ct-reason" data-kind="${action}" data-index="${index}" class="ct-form">
      <p>${note}</p><label>理由<textarea rows="5" name="reason" required maxlength="300"></textarea></label>
      <button class="ct-button ct-primary">确认${title}</button></form>`)
    dialogBody.querySelector('textarea').focus()
  }

  async function answer (action, index, reason) {
    if (action === 'appeal') return post(`/${id}/appeal`, {reason}, '申诉已提交。')
    const item = data.list[index]
    if (action === 'approve' || action === 'reject') {
      return post(`/${id}/review`, {entryId: item.id, version: item.version, approve: action === 'approve', reason}, '审核结果已保存。')
    }
    return post(`/${id}/moderate`, {ballotId: item.id, version: item.version, voided: action !== 'restore', reason}, '选票复核结果已保存。')
  }


  async function load () {
    view.setAttribute('aria-busy', 'true')
    try {
      if (creating) {
        view.innerHTML = newContest()
        refreshEstimate(view.querySelector('#ct-new'), true)
      } else if (!id) {
        view.innerHTML = renderList(await get(`${userApi}?p=${page}&phase=${phase}`))
      } else {
        if (!/^\d{1,19}$/.test(id)) throw new Error('活动编号无效。')
        data = await get(`${api}/${id}` + (admin ? `?section=${section}&p=${page}` : ''))
        view.innerHTML = admin ? renderAdmin(data) : renderDetail(data)
        updateCounter()
      }
    } finally {
      view.setAttribute('aria-busy', 'false')
    }
  }

  async function click (action, index) {
    switch (action) {
      case 'guide':
        guide()
        break
      case 'grid':
      case 'list':
        view.querySelector('.ct-events').classList.toggle('ct-compact', action === 'list')
        view.querySelectorAll('.ct-layout button').forEach(control => {
          control.setAttribute('aria-pressed', String(control.dataset.action === action))
        })
        break
      case 'share': {
        const link = `${location.origin}${location.pathname}?id=${id}`
        try {
          await navigator.clipboard.writeText(link)
          message('活动链接已复制。')
        } catch {
          modal('复制活动链接', `<input readonly value="${safe(link)}" aria-label="活动链接">`)
          dialogBody.querySelector('input').select()
        }
        break
      }
      case 'read':
        showEntry(index)
        break
      case 'close':
        if (saveProgress) saveProgress()
        dialog.close()
        break
      case 'draw':
        await post(`/${id}/draw`, {}, '已领取选票。')
        break
      case 'abstain':
        if (confirm('确认整票弃权？投票截止前仍可修改。')) {
          await post(`/${id}/ballot`, {version: data.ballot.version, choices: []}, '已弃权。')
        }
        break
      case 'settle':
        if (confirm('确认结算？如满足公布条件，结果将立即对所有用户可见。')) {
          await post(`/${id}/settle`, {}, result => result.extended ? '参评样本不足，投票已延期。' : '结算完成，结果已公布。')
        }
        break
      case 'approve':
        if (confirm('确认通过该作品？')) await answer(action, index, '')
        break
      case 'appeal':
      case 'reject':
      case 'restore':
      case 'uphold':
      case 'void':
        ask(action, index)
        break
    }
  }

  async function submit (form) {
    const el = form.elements
    if (form.id === 'ct-new') {
      const input = creationInput(form)
      if (confirm('确认发布活动并锁定规则及投票资格？')) await post('', input)
    } else if (form.id === 'ct-entry') {
      const entry = {
        title: el.title.value.trim(),
        content: el.content.value.trim(),
        imageUrl: canonicalImage(el.imageUrl?.value),
        version: data.myEntry?.version || 0
      }
      if (!entry.title) throw new Error('请填写作品名称。')
      if (data.contest.format !== 'TEXT' && !entry.imageUrl) throw new Error('请先上传作品图片。')
      if (data.contest.format !== 'IMAGE' && !entry.content) throw new Error('请填写作品正文。')
      await post(`/${id}/entry`, entry, '投稿已收到，请等待审核。')
    } else if (form.id === 'ct-ballot') {
      const choices = Array.from(form.querySelectorAll('input:checked'), field => Number(field.value))
      if (!choices.length || choices.length > data.contest.maxChoices) throw new Error('请选择允许范围内的作品。')
      await post(`/${id}/ballot`, {choices, version: data.ballot.version}, '选票已保存。')
    } else if (form.id === 'ct-reason') {
      const reason = el.reason.value.trim()
      if (!reason) {
        el.reason.setCustomValidity('请填写理由。')
        el.reason.reportValidity()
        return
      }
      dialog.close()
      await answer(form.dataset.kind, Number(form.dataset.index), reason)
    }
  }

  function errorNotice (error) {
    message(error instanceof TypeError ? '请求未确认，请检查网络后重试。' : error.message, true)
  }

  dialog.addEventListener('cancel', () => { if (saveProgress) saveProgress() })
  window.addEventListener('pagehide', () => { if (dialog.open && saveProgress) saveProgress() })

  root.addEventListener('click', event => {
    const button = event.target.closest('[data-action]')
    if (button && !writing) click(button.dataset.action, Number(button.dataset.index)).catch(errorNotice)
  })

  root.addEventListener('submit', event => {
    event.preventDefault()
    if (!writing && !uploading) submit(event.target).catch(errorNotice)
  })

  root.addEventListener('input', event => {
    const field = event.target
    if (field.name === 'choice') updateCounter()
    if (field.name === 'reason') field.setCustomValidity('')
    if (field.form?.id === 'ct-new') refreshEstimate(field.form, field.name === 'format')
  })

  root.addEventListener('change', event => {
    if (event.target.name === 'file') uploadImage(event.target).catch(errorNotice)
  })

  load().catch(error => {
    view.innerHTML = '<p class="ct-message"><a href="?phase=ALL">返回评选大厅</a></p>'
    errorNotice(error)
  })
})()
