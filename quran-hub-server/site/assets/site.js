{
  // Remember an explicit language choice so the home page does not redirect again.
  for (const a of document.querySelectorAll('[data-lang]')) {
    a.addEventListener('click', () => { try { localStorage.setItem('qh-lang', a.dataset.lang); } catch (e) {} });
  }

  // Feature showcase: the phone on the side shows the screen of the step in view.
  const steps = [...document.querySelectorAll('.step')];
  const shots = [...document.querySelectorAll('.stage img')];
  const show = id => {
    for (const s of steps) s.classList.toggle('on', s.dataset.shot === id);
    for (const i of shots) i.classList.toggle('on', i.dataset.shot === id);
  };
  if (steps.length && 'IntersectionObserver' in window) {
    const stepObserver = new IntersectionObserver(entries => {
      for (const e of entries) if (e.isIntersecting) show(e.target.dataset.shot);
    }, { rootMargin: '-45% 0px -45% 0px' });
    for (const s of steps) stepObserver.observe(s);
    show(steps[0].dataset.shot);
  } else {
    for (const s of steps) s.classList.add('on');
  }
}
