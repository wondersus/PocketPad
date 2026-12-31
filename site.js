(() => {
  const html = document.documentElement
  const pick = selector => document.querySelector(selector)
  const all = selector => document.querySelectorAll(selector)
  const prefersDark = matchMedia('(prefers-color-scheme: dark)')
  const reduce = matchMedia('(prefers-reduced-motion: reduce)')
  const small = matchMedia('(max-width: 840px)')
  const modes = pick('#modes')
  const theme = pick('#theme')
  const menu = pick('.menu')
  const nav = pick('nav')
  const copy = pick('#copy')
  const url = pick('#apk').href
  const isEnglish = () => html.lang === 'en'
  const storage = (key,value) => { try { localStorage.setItem('pad-'+key,value) } catch {} }

  const translations = []
  for (const [key,attr] of [['en','textContent'],['label','aria-label'],['alt','alt']]) {
    for (const el of all('[data-'+key+']')) {
      const original = attr === 'textContent' ? el.textContent : el.getAttribute(attr)
      translations.push(english => {
        const text = english ? el.dataset[key] : original
        if (attr === 'textContent') el.textContent = text
        else el.setAttribute(attr,text)
      })
    }
  }

  function localize() {
    const english = isEnglish()
    translations.forEach(apply => apply(english))
    document.title = english ? 'PocketPad · Your phone, a Bluetooth gamepad' : 'PocketPad · 把手机变成蓝牙手柄'
  }
  function appearance() {
    const mode = html.dataset.mode
    html.dataset.theme = mode === 'auto' ? (prefersDark.matches ? 'dark' : 'light') : mode
    pick('meta[name=theme-color]').content = html.dataset.theme === 'dark' ? '#15141c' : '#faf9ff'
    for (const option of modes.children) option.setAttribute('aria-pressed',option.dataset.mode === mode)
    theme.querySelector('use').setAttribute('href','#i-'+({auto:'auto',light:'sun',dark:'moon'})[mode])
  }
  function change(update) {
    if (reduce.matches || !document.startViewTransition) return update()
    document.startViewTransition(update)
  }
  function toggle(trigger,open) {
    trigger.setAttribute('aria-expanded',open)
    if (trigger === theme) modes.hidden = !open
    else {
      nav.classList.toggle('shown',open)
      menu.querySelector('use').setAttribute('href',open ? '#i-close' : '#i-menu')
    }
  }
  function dismiss() {
    toggle(theme,false)
    toggle(menu,false)
  }
  localize()
  appearance()
  prefersDark.addEventListener('change',() => { if (html.dataset.mode === 'auto') change(appearance) })
  for (const trigger of [theme,menu]) {
    trigger.onclick = () => {
      const open = trigger.getAttribute('aria-expanded') !== 'true'
      dismiss()
      toggle(trigger,open)
      if (open && trigger === menu) nav.querySelector('a').focus({preventScroll:true})
    }
  }
  for (const option of modes.children) {
    option.onclick = () => {
      dismiss()
      theme.focus({preventScroll:true})
      storage('theme',option.dataset.mode)
      change(() => { html.dataset.mode = option.dataset.mode; appearance() })
    }
  }
  pick('#lang').onclick = () => {
    dismiss()
    const lang = isEnglish() ? 'zh' : 'en'
    storage('lang',lang)
    const address = new URL(location)
    address.searchParams.set('lang',lang)
    history.replaceState(null,'',address)
    change(() => {
      html.lang = lang === 'en' ? 'en' : 'zh-CN'
      localize()
    })
  }
  document.addEventListener('keydown', event => {
    if (event.key !== 'Escape') return
    if (!modes.hidden) theme.focus()
    if (nav.classList.contains('shown')) menu.focus()
    dismiss()
  })
  document.addEventListener('pointerdown',e => {
    if (!e.target.closest('.theme-area, .menu, nav')) dismiss()
  })
  document.addEventListener('focusin',e => {
    if (!e.target.closest('.theme-area, .menu, nav')) dismiss()
  })
  nav.addEventListener('click',dismiss)
  small.addEventListener('change',dismiss)
  const tabs = Array.from(nav.querySelectorAll('a[href^="#"]'))
  const sections = tabs.map(a => pick(a.hash))
  const header = pick('header')
  const dock = pick('.dock')
  dock.querySelector('a').href = url
  let previous = 0
  let updating = false
  function syncPosition() {
    updating = false
    const y = window.innerHeight * .32
    let current = 0
    sections.forEach((el,i) => { if (el.getBoundingClientRect().top <= y) current=i })
    if (scrollY+innerHeight >= html.scrollHeight-4) current = tabs.length-1
    const hideDock = pick('.downloads').getBoundingClientRect().bottom > 60
    if (current !== previous) {
      tabs[previous].removeAttribute('aria-current')
      tabs[current].setAttribute('aria-current','location')
      previous = current
    }
    if (dock.hidden !== hideDock) dock.hidden = hideDock
    header.classList.toggle('raised',scrollY > 10)
  }
  function onScroll() {
    if (updating) return
    updating = true
    requestAnimationFrame(syncPosition)
  }
  new ResizeObserver(onScroll).observe(document.body)
  addEventListener('scroll',onScroll,{passive:true})
  syncPosition()

  for (const step of all('.steps button')) {
    step.onclick = () => {
      for (const btn of all('.steps button')) btn.setAttribute('aria-expanded',step === btn)
      pick('.guide-art').dataset.step = step.firstElementChild.textContent
    }
  }
  for (const question of all('.questions button')) {
    question.onclick = () => question.setAttribute('aria-expanded',question.getAttribute('aria-expanded') !== 'true')
  }
  function show(id) {
    dismiss()
    pick('#'+id).showModal()
  }
  for (const trigger of all('[data-open]')) trigger.onclick = () => show(trigger.dataset.open)
  pick('#show-qr').onclick = () => show('qr')
  for (const dialog of all('dialog')) {
    dialog.querySelector('.dismiss').onclick = () => dialog.close()
    dialog.addEventListener('click',e => {
      if (e.target !== dialog) return
      const rect = dialog.getBoundingClientRect()
      if (e.clientX < rect.left || e.clientX > rect.right || e.clientY < rect.top || e.clientY > rect.bottom) dialog.close()
    })
  }
  let copyTimer
  copy.onclick = async () => {
    try {
      await navigator.clipboard.writeText(url)
      copy.querySelector('span').textContent = isEnglish() ? 'Copied' : '已复制'
      copy.querySelector('use').setAttribute('href','#i-check')
      clearTimeout(copyTimer)
      copyTimer = setTimeout(() => {
        copy.querySelector('span').textContent = isEnglish() ? 'Copy APK link' : '复制下载链接'
        copy.querySelector('use').setAttribute('href','#i-copy')
      },1800)
    } catch {
      const manual = pick('#manual-copy')
      manual.hidden = false
      manual.value = url
      manual.select()
    }
  }
})()
