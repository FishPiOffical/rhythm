(() => {
  const root = document.querySelector('.moderation-center')
  const dialogs = root ? Array.from(root.querySelectorAll('.moderation-center__dialog')) : []
  if (dialogs.length && typeof dialogs[0].showModal === 'function') {
    let active = null
    let returnFocus = null
    const dialogFor = hash => dialogs.find(dialog => `#${dialog.id}` === hash)
    const open = (dialog, trigger) => {
      if (active === dialog) return
      if (active) active.close()
      if (!returnFocus && trigger) returnFocus = trigger
      active = dialog
      dialog.showModal()
    }
    const close = dialog => {
      if (active !== dialog) return
      active = null
      dialog.close()
      if (dialogFor(window.location.hash)) window.history.replaceState(null, '', window.location.pathname + window.location.search)
      if (returnFocus) returnFocus.focus()
      returnFocus = null
    }
    const exitEditor = dialog => window.location.assign(dialog.querySelector('[data-moderation-exit]').href)

    root.classList.add('moderation-center--dialogs-ready')
    root.addEventListener('click', event => {
      const trigger = event.target.closest('[data-moderation-open], [data-moderation-close]')
      if (!trigger || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
      const dialog = trigger.hasAttribute('data-moderation-open') ? dialogFor(trigger.hash) : trigger.closest('dialog')
      if (!dialog) return
      event.preventDefault()
      if (trigger.hasAttribute('data-moderation-open')) open(dialog, trigger)
      else close(dialog)
    })
    dialogs.forEach(dialog => dialog.addEventListener('cancel', event => {
      event.preventDefault()
      if (dialog.hasAttribute('data-moderation-initial')) exitEditor(dialog)
      else close(dialog)
    }))
    const initial = root.querySelector('[data-moderation-initial]') || dialogFor(window.location.hash)
    if (initial) open(initial, Array.from(root.querySelectorAll('[data-moderation-open]')).find(trigger => trigger.hash === `#${initial.id}`))
  }

  const form = document.querySelector('[data-moderation-preview]')
  if (!form || !window.fetch || !window.SubmitEvent || !('submitter' in SubmitEvent.prototype)) return

  const status = form.querySelector('[data-preview-status]')
  const result = form.querySelector('[data-preview-result]')
  const buttons = Array.from(form.querySelectorAll('button[name="mode"]'))
  const suggestions = form.elements.namedItem('sampleSuggestion')
  const categories = form.elements.namedItem('sampleCategory')
  const label = (select, value) => Array.from(select.options).find(option => option.value === value)?.textContent
  const actions = { PASS: '通过', REVIEW: '放行并复核', REJECT: '拒绝', RETRY: '拒绝并提示重试' }
  let pending = false
  let draftVersion = 0

  form.addEventListener('change', event => {
    if (!event.target.matches('[data-rule-category]')) return
    draftVersion += 1
    const group = event.target.closest('[data-rule-group]')
    const byAction = new Map()
    group.querySelectorAll('[data-rule-category]').forEach(select => {
      if (!byAction.has(select.value)) byAction.set(select.value, [])
      byAction.get(select.value).push(select.dataset.ruleCategory)
    })
    group.querySelector('[data-rule-summary]').replaceChildren(...Array.from(byAction, ([action, names]) => {
      const row = document.createElement('li')
      const title = document.createElement('strong')
      const categories = document.createElement('span')
      title.textContent = actions[action]
      categories.textContent = names.join('、')
      row.append(title, categories)
      return row
    }))
    result.hidden = true
  })

  form.addEventListener('submit', async event => {
    const mode = event.submitter?.name === 'mode' ? event.submitter.value : null
    if (!mode) return
    event.preventDefault()
    if (pending) return
    if (mode === 'provider' && !form.elements.namedItem('sample').value.trim()) {
      result.hidden = true
      status.textContent = '请输入测试文本'
      form.elements.namedItem('sample').focus()
      return
    }
    const data = new URLSearchParams(new FormData(form))
    data.set('mode', mode)
    const submittedVersion = draftVersion
    pending = true
    buttons.forEach(button => { button.disabled = true })
    result.hidden = true
    status.textContent = '试跑中…'
    try {
      const response = await fetch(form.action, {
        method: 'POST', credentials: 'same-origin', headers: { Accept: 'application/json' }, body: data
      })
      if (response.status === 409) throw new Error('规则已更新，请刷新后重试')
      if (response.redirected || response.status === 401 || response.status === 403) throw new Error('会话已失效或无权限，请重新登录')
      if (!response.ok) throw new Error('试跑失败，请重试')
      const preview = await response.json()
      if (submittedVersion !== draftVersion) {
        status.textContent = '规则已修改，请重新试跑'
        return
      }
      const suggestion = label(suggestions, preview.suggestion)
      const category = label(categories, preview.category)
      if (!suggestion || !category || !Object.prototype.hasOwnProperty.call(actions, preview.current)
        || !Object.prototype.hasOwnProperty.call(actions, preview.draft)) {
        throw new Error('试跑结果无法读取，请重试')
      }
      result.querySelector('[data-result-signal]').textContent = `${preview.verified ? '' : '审核不可用 · '}${suggestion} · ${category}`
      result.querySelector('[data-result-current]').textContent = actions[preview.current]
      result.querySelector('[data-result-draft]').textContent = actions[preview.draft]
      result.hidden = false
      status.textContent = ''
    } catch (failure) {
      status.textContent = failure instanceof TypeError || failure instanceof SyntaxError ? '试跑失败，请重试' : failure.message
    } finally {
      pending = false
      buttons.forEach(button => { button.disabled = false })
    }
  })
})()
