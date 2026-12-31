(() => {
  const pad = document.querySelector('#controller')
  const tones = document.querySelector('.tones')
  const reduce = matchMedia('(prefers-reduced-motion:reduce)')
  const palettes = [
    ['鸢尾','Iris','14131b 24212f 423b53 c7b5ff 2a184e 8de2c4 093428 f3efff'],
    ['潮汐','Tide','081720 0f2634 26495d 86d5ff 002f46 bcd2ff 152d56 ebf7ff'],
    ['蕨绿','Fern','0d1713 182720 304c3b addf88 1c370a 85dfca 00392e f0f9ec'],
    ['蜜桃','Peach','211315 301f21 603b36 ffae8a 51240c ffd886 453001 fff0e9'],
    ['亚麻','Linen','f7f2e7 ede7d9 dcd4bd 9d391f ffffff 30644b ffffff 272219'],
    ['薄雾','Mist','e8f4f3 d9eae8 c2dcd9 006964 ffffff 4f54a3 ffffff 122526'],
    ['纯黑','Pure black','000000 111111 363636 ffffff 000000 d0d0d0 000000 ffffff']
  ]
  const fields = ['base','shell','btn','stick','ink','other','second','lab']
  let selected = 0
  function nameTones() {
    Array.from(tones.children).forEach((item,i) => {
      const title = palettes[i][document.documentElement.lang === 'en' ? 1 : 0]
      item.setAttribute('aria-label',title)
      item.title = title
      item.setAttribute('aria-pressed',selected === i)
    })
  }
  for (const [i,[,,values]] of palettes.entries()) {
    const button = document.createElement('button')
    const colors = values.split(' ')
    button.style.setProperty('--chip','#'+(i<4?colors[3]:colors[0]))
    button.innerHTML = '<svg aria-hidden="true"><use href="#i-check"/></svg>'
    button.onclick = () => {
      selected = i
      fields.forEach((key,k) => pad.style.setProperty('--'+key,'#'+colors[k]))
      for (const key of ['a','x','b','y','dpad','char']) {
        if (i === 6) pad.style.setProperty('--'+key,key==='char'?'#fff':'#353535')
        else pad.style.removeProperty('--'+key)
      }
      nameTones()
    }
    tones.append(button)
  }
  nameTones()
  document.querySelector('[data-open=looks]').addEventListener('click',nameTones)
  document.querySelector('#preview').onclick = () => {
    document.querySelector('#looks').close()
    document.querySelector('.showcase').scrollIntoView({block:'center'})
  }

  const sound = document.querySelector('#audio')
  const demo = document.querySelector('#demo')
  const device = document.querySelector('.device')
  const placeholder = document.createComment('controller')
  device.before(placeholder)
  document.querySelector('#expand').onclick = () => {
    clearTouches()
    demo.querySelector('.demo-stage').append(device)
    demo.showModal()
  }
  demo.addEventListener('close',() => {
    clearTouches()
    device.style.animation = 'none'
    placeholder.after(device)
  })
  const extraSound = document.querySelector('.demo-sound')
  let player
  const buffers = {}
  let last = 0
  async function enableSound() {
    player ??= new AudioContext()
    await player.resume()
    await Promise.all(['key','tick'].map(async name => {
      if (buffers[name]) return
      const file = await fetch('assets/'+name+'.wav')
      buffers[name] = await player.decodeAudioData(await file.arrayBuffer())
    }))
  }
  function click(which='key') {
    if (!buffers[which] || sound.getAttribute('aria-pressed') !== 'true') return
    if (which === 'tick' && performance.now()-last < 42) return
    last = performance.now()
    const node = player.createBufferSource()
    node.buffer = buffers[which]
    node.connect(player.destination)
    node.start()
  }
  extraSound.onclick = sound.onclick = async () => {
    let on = sound.getAttribute('aria-pressed') !== 'true'
    if (on) {
      try { await enableSound() }
      catch { on = false }
    }
    for (const button of [sound,extraSound]) {
      button.setAttribute('aria-pressed',on)
      button.querySelector('use').setAttribute('href',on?'#i-sound':'#i-mute')
    }
    if (on) click()
  }

  const pointers = new Map()
  const keyFor = e => e.target.closest('.pad-button')
  const portrait = matchMedia('(orientation:portrait)')
  function clearTouches() {
    pointers.forEach((_,id) => reset(id))
  }
  function reset(id) {
    const press = pointers.get(id)
    if (!press) return
    pointers.delete(id)
    release(press.button)
  }
  function release(b) {
    if (!b) return
    for (const p of pointers.values()) if (p.button === b) return
    b.classList.remove('held')
    b.style.removeProperty('--travel')
    b.style.removeProperty('--pressure')
    if (b.matches('.stick')) b.firstChild.style.transform = ''
  }
  function slideTargets(b) {
    const group = b.matches('.face') ? '.face' : b.matches('.dpad button') ? '.dpad button' : ''
    if (!group) return null
    return Array.from(pad.querySelectorAll(group),key => {
      const box = key.getBoundingClientRect()
      return {key, x:box.x+box.width/2, y:box.y+box.height/2, range:key.offsetWidth*.76}
    })
  }
  function slide(p,e) {
    let closest = Infinity, next = null
    for (const {key,x,y,range} of p.targets) {
      const distance = Math.hypot(e.clientX-x,e.clientY-y)
      if (distance <= range && distance < closest) {
        closest = distance
        next = key
      }
    }
    if (next === p.button) return
    const old = p.button
    p.button = next
    release(old)
    if (next) {
      next.classList.add('held')
      click()
    }
  }
  function move(e) {
    const p = pointers.get(e.pointerId)
    if (!p) return
    if (p.targets) return slide(p,e)
    const b = p.button
    if (b.matches('.stick,.trigger')) {
      const dx = e.clientX-p.x, dy = e.clientY-p.y
      const x = dx * p.cos + dy * p.sin, y = dy * p.cos - dx * p.sin
      if (b.matches('.stick')) {
        const dist = Math.hypot(x,y)
        const factor = Math.min(1,p.radius/Math.max(dist,1))
        b.firstChild.style.transform = 'translate('+x*factor+'px,'+y*factor+'px)'
        const segment = Math.round(6*Math.atan2(y,x)/Math.PI)
        if (segment !== p.segment && dist > p.radius*.35) { click('tick'); p.segment=segment }
      } else {
        const progress = Math.min(1,Math.max(.06,y/(p.radius*4)))
        b.style.setProperty('--travel',progress*27+'%')
        b.style.setProperty('--pressure',progress)
      }
    }
  }
  function flourish(button) {
    if (reduce.matches || demo.open) return
    const el = document.querySelector(button.matches('.face') ? '.smile' : '.plus')
    el.animate([{transform:'none'},{transform:'translateY(-9%) rotate(13deg)',offset:.32},{transform:'none'}],{duration:390,easing:'ease-out'})
  }
  pad.onpointerdown = e => {
    const b = keyFor(e)
    if (!b || e.button !== 0) return
    if (b.matches('.stick,.trigger') && b.classList.contains('held')) return
    const box = b.getBoundingClientRect()
    const angle = demo.open ? (portrait.matches?Math.PI/2:0) : -10*Math.PI/180
    const stick = b.matches('.stick')
    const centerX = box.x+box.width/2,centerY = box.y+box.height/2
    const radius = b.offsetWidth*.28
    b.setPointerCapture(e.pointerId)
    pointers.set(e.pointerId,{button:b,x:stick?centerX:e.clientX,y:stick?centerY:e.clientY,
      cos:Math.cos(angle),sin:Math.sin(angle),radius,targets:slideTargets(b)})
    b.classList.add('held')
    move(e)
    click()
    flourish(b)
  }
  pad.onpointermove = move
  for (const type of ['pointerup','pointercancel','lostpointercapture']) pad.addEventListener(type,e => reset(e.pointerId))
  pad.addEventListener('contextmenu',e => e.preventDefault())
  pad.onclick = e => {
    if (e.detail !== 0) return
    const b = keyFor(e)
    if (!b) return
    click()
    flourish(b)
    if (!reduce.matches) b.animate([{scale:1},{scale:.82},{scale:1}],{duration:280})
  }
  window.addEventListener('blur',clearTouches)
  portrait.addEventListener('change',clearTouches)
  document.addEventListener('visibilitychange',clearTouches)
})()
