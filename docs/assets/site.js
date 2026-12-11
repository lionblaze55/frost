// Frost website script: draws the phone screens, fills the screens carousel and feature list, and wires the
// carousel buttons. Edit the T (screens) and F (features) arrays to change the text.
//
// The drawings use Frost's real layout. Numbers are in cqw (1% of the phone screen's width) for a 1080×2408 screen
// with the default 4×6 grid, where 1dp = .243cqw. They were taken from Geo.kt, FolderView.kt, MenuView.kt,
// LibraryPage.kt and TodayPage.kt; if the app's layout changes, update the constants marked "geometry" below.
{
// superellipse (n = 5), the same outline Frost uses for its default icon shape
const N=72,n=5,pts=[];for(let i=0;i<N;i++){const t=i/N*2*Math.PI,c=Math.cos(t),s=Math.sin(t);pts.push([(.5+.5*Math.sign(c)*Math.abs(c)**(2/n)).toFixed(4),(.5+.5*Math.sign(s)*Math.abs(s)**(2/n)).toFixed(4)])}
document.getElementById('sep').setAttribute('d','M'+pts.map(p=>p.join(' ')).join('L')+'Z');

// generic glyphs, 24×24, white strokes
const G={phone:'M6.5 3.5h3l1.8 4.6-2.1 1.2a11 11 0 0 0 5.5 5.5l1.2-2.1 4.6 1.8v3a2 2 0 0 1-2 2A16.5 16.5 0 0 1 4.5 5.5a2 2 0 0 1 2-2z',
 msg:'M4 5h16v11H10l-5 4v-4H4z',mail:'M3 6h18v12H3zM3 7l9 6.5L21 7',cam:'M3.5 8h4l2-2.5h5l2 2.5h4v11h-17zM12 10.5a3.2 3.2 0 1 0 0 6.4 3.2 3.2 0 0 0 0-6.4z',
 photo:'M3 18l5.5-6.5 4 4.5 3-3L21 18zM16 6.5a1.8 1.8 0 1 0 0 3.6 1.8 1.8 0 0 0 0-3.6z',music:'M9 17.5V5.5l10-2v12M9 17.5a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM19 15.5a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z',
 clock:'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17zM12 7.5V12l3 2',cal:'M4 6h16v14H4zM4 10h16M8 3.5v4M16 3.5v4',
 note:'M5 4h14v16H5zM8 9h8M8 13h8M8 17h5',pin:'M12 21s-6.5-6-6.5-11a6.5 6.5 0 0 1 13 0c0 5-6.5 11-6.5 11zM12 7.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z',
 sun:'M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM12 2.5v2.5M12 19v2.5M2.5 12H5M19 12h2.5M5.3 5.3l1.8 1.8M16.9 16.9l1.8 1.8M5.3 18.7l1.8-1.8M16.9 7.1l1.8-1.8',
 gear:'M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1',
 files:'M3 6.5h7l2 2h9v10.5H3z',web:'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17zM15.5 8.5l-2 5-5 2 2-5z',calc:'M6 3.5h12v17H6zM8.5 7h7M9 11h.01M12 11h.01M15 11h.01M9 14.5h.01M12 14.5h.01M15 14.5h.01M9 18h.01M12 18h.01M15 18h.01',
 book:'M5 4.5h6a2 2 0 0 1 2 2V20a2 2 0 0 0-2-2H5zM19 4.5h-6M19 4.5V18h-6',heart:'M12 20s-7.5-4.6-7.5-10A4.3 4.3 0 0 1 12 7.4 4.3 4.3 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10z',
 mic:'M12 3.5a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0v-5a3 3 0 0 0-3-3zM6 11.5a6 6 0 0 0 12 0M12 17.5v3',bag:'M5 8h14l-1 12H6zM9 8V6.5a3 3 0 0 1 6 0V8',
 play:'M8 5.5v13l10.5-6.5z',chat:'M4 6h11v8H8l-4 3zM15 9h5v8l-3-2h-6v-1',search:'M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13zM15.5 15.5L20 20',
 grid:'M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z',pencil:'M4 20l1-4L16 5l3 3L8 19zM14 7l3 3',palette:'M12 3.5a8.5 8.5 0 1 0 0 17c1 0 1.5-.7 1.5-1.5 0-1.5 1-2 2.5-2h1.5a3 3 0 0 0 3-3 8.5 8.5 0 0 0-8.5-10.5z',
 info:'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17zM12 11v5.5M12 7.8v.01',hide:'M2.5 12C5 7.5 8.3 5.5 12 5.5s7 2 9.5 6.5c-2.5 4.5-5.8 6.5-9.5 6.5S5 16.5 2.5 12zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM4 3.5l16.5 17',
 trash:'M4 7h16M9 7V4.5h6V7M6 7l1 13h10l1-13M10 11v5.5M14 11v5.5'};
const svg=(k,c='#fff')=>`<svg viewBox="0 0 24 24" fill="none" stroke="${c}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="${G[k]}"/></svg>`;
const gr=(a,b)=>`linear-gradient(160deg,${a},${b})`;
const A=[['Calendar','cal','#fff','#eee','#e5393b'],['Photos','photo','#ffb648','#ff6f61'],['Camera','cam','#8e9aa8','#5d6876'],['Mail','mail','#4fb4ff','#1f6fe5'],
 ['Clock','clock','#2b2b30','#111'],['Weather','sun','#59b8ff','#2f6fe0'],['Notes','note','#ffe27a','#f7c948','#7a5a00'],['Maps','pin','#7ee08a','#2fb36b'],
 ['Music','music','#ff6b8b','#e8335b'],['Podcasts','mic','#b78cff','#7b47e6'],['Files','files','#60a8ff','#2f6fe0'],['Books','book','#ffa24d','#f26b1d'],
 ['Health','heart','#fff','#f0f0f0','#ff375f'],['Store','bag','#5ad1ff','#1f8fe5'],['Video','play','#3a3a40','#18181b'],['Calculator','calc','#4a4a50','#232327'],
 ['Chat','chat','#6be08a','#22b35a'],['Browser','web','#5ab8ff','#1f78e5'],['Settings','gear','#9aa3ad','#5f6873'],['Recorder','mic','#ff7a6b','#e8463b'],
 ['Phone','phone','#6be08a','#22b35a'],['Messages','msg','#6be08a','#22b35a'],['Contacts','heart','#c9ced6','#8f97a3'],['Wallet','bag','#2b2b30','#111'],
 ['Fitness','heart','#ff9f43','#ee5a24'],['News','note','#ff6b6b','#c0392b'],['Translate','web','#7f8cff','#4b55d6']];
// geometry (cqw of the screen's width): icon size, grid top, column and row pitch, side margin, dock icons' y
const ICON=15.19,GT=17.87,PX=23.77,PY=25.66,MX=6.76,DY=197.31+(22.69-15.19)/2;
const at=(x,y)=>`left:${x.toFixed(2)}cqw;top:${y.toFixed(2)}cqw`;
const tile=(a,size)=>`<div class="tile" style="background:${gr(a[2],a[3])}">${svg(a[1],a[4]||'#fff')}</div>`;
const icon=(a,x,y,{lab=true,del=false,jig=false,k=0}={})=>`<div class="ic${jig?' jig'+(k%2?' b':''):''}" style="${at(x,y)}">${del?'<i class="del"></i>':''}${tile(a)}${lab?`<span class="lab">${a[0]}</span>`:''}</div>`;
const UT=[15,10,18,2,5,13,22,23,14];
const folderIcon=(x,y,o={})=>`<div class="ic fold${o.jig?' jig':''}" style="${at(x,y)}">${o.del?'<i class="del"></i>':''}<div class="tile">${UT.map((i,j)=>`<i class="mini" style="left:${(11.5+(j%3)*28.89).toFixed(2)}%;top:${(11.5+Math.floor(j/3)*28.89).toFixed(2)}%;background:${gr(A[i][2],A[i][3])}"></i>`).join('')}</div><span class="lab">Utilities</span></div>`;
const HOME=[0,1,2,3,4,5,6,7,8,9,10,-1,11,12,24,16,25,19,26,1,7,3,9,6];
const grid=(o={})=>HOME.map((ai,s)=>{const x=MX+(s%4)*PX,y=GT+Math.floor(s/4)*PY;return ai<0?folderIcon(x,y,o):icon(A[ai],x,y,{...o,k:s})}).join('');
const dock=(o={})=>`<div class="dock"></div>`+[20,21,17,8].map((ai,i)=>icon(A[ai],MX+i*PX,DY,{...o,lab:false,k:i})).join('');
const status='<span class="sb">10:08</span><i class="sbr"></i>';
const pill=`<div class="pill">${svg('search')}<span>Search</span></div>`;
const homeScene=()=>`<div class="wall dim"></div>${grid()}${pill}${dock()}`;
const bar=t=>`<div class="bar">${svg('search','rgba(255,255,255,.7)')}<span>${t}</span></div>`;
const S={
 home:()=>homeScene()+status,
 folder:()=>`<div class="scene blurred">${homeScene()}</div><div class="shade"></div>${status}<div class="ftitle">Utilities</div><div class="panel"></div>`+
   UT.map((ai,j)=>icon(A[ai],10.51+9.07+(j%3)*22.82,63.5+8.33+Math.floor(j/3)*22.82)).join(''),
 library:()=>{
   const L={};for(const a of A){const k=a[0][0];(L[k]=L[k]||[]).push(a)}
   const keys=Object.keys(L).sort();let y=19.44,h='';
   for(const k of keys){h+=`<span class="lh" style="top:${(y+3.4).toFixed(2)}cqw">${k}</span>`;y+=9.23;for(const a of L[k].sort((p,q)=>p[0].localeCompare(q[0]))){h+=`<div class="lr" style="top:${y.toFixed(2)}cqw"><div class="ic">${tile(a)}</div>${a[0]}</div>`;y+=13.6}}
   const top=21.86,av=222.96-top-7.78,st=Math.min(av/keys.length,4.86);
   return `<div class="wall blur"></div><div class="shade" style="background:rgba(0,0,0,.18)"></div>${status}${bar('App Library')}${h}<div class="az" style="top:${(top+(av-st*keys.length)/2).toFixed(2)}cqw">${keys.map(k=>`<span>${k}</span>`).join('')}</div>`},
 today:()=>`<div class="wall blur"></div><div class="shade" style="background:rgba(0,0,0,.18)"></div>${status}${bar('Search')}`+
   `<div class="card" style="top:19.92cqw;height:40.86cqw"><small>FRIDAY</small><div class="big">11</div><div class="ev"><i></i>Team call · 2:30 PM</div><div class="ev"><i style="background:#7ee08a"></i>Pick up groceries</div></div>`+
   `<div class="card" style="top:63.7cqw;height:92.2cqw"><small>My feeds</small>${[['Open-source launcher roundup for 2026','#6c8cff'],['Hands-on with a new budget tablet','#ff8a65'],['How to read RSS without an algorithm','#4dd0b5'],['Weekend projects for old phones','#ffd34d'],['A beginner’s guide to self-hosting','#c56cf0']].map(([t,c])=>`<div class="news"><i style="background:${gr(c,'#ffffff44')}"></i><span>${t}</span></div>`).join('')}</div>`+
   `<div class="card" style="top:158.82cqw;height:40.86cqw"><small>WEATHER</small><div class="big">54°</div><div class="ev" style="opacity:.85">Partly cloudy · H 58° L 41°</div></div>`,
 menu:()=>`<div class="scene blurred">${homeScene()}</div><div class="shade"></div>${status}`+icon(A[8],MX,GT+2*PY,{lab:false})+
   `<div class="menu">${[['Edit Home Screen','grid'],['Rename','pencil'],['Edit Icon','palette'],['App Info','info'],['Hide App','hide'],['Delete App','trash',1]].map(([t,k,r])=>`<div class="${r?'red':''}">${t}${svg(k,r?'#ff453a':'#fff')}</div>`).join('')}</div>`,
 edit:()=>`<div class="wall dim"></div>${grid({del:true,jig:true})}${dock({del:true,jig:true})}${status}<span class="ebtn" style="left:3.89cqw">Edit</span><span class="ebtn" style="right:3.89cqw">Done</span>`
};
const T=[['home','Home screen','A tidy grid that fits your screen, with a frosted dock and a Search button.'],
 ['folder','Folders','They zoom open from their icon. Drag apps in or out, and tap the name to rename one.'],
 ['library','App Library','All your apps from A to Z. Search, or drag down the letters to jump around.'],
 ['today','Today View','A page of your favourite widgets, like your news feed, calendar or weather.'],
 ['menu','Long-press menu','Press and hold any app for shortcuts, renaming, a new icon, hiding and more.'],
 ['edit','Edit mode','Icons jiggle so you can move them around, add widgets, or tidy things away. Undo is always there.']];
document.getElementById('track').innerHTML=T.map(([k,t,d])=>`<figure class="shotcard"><div class="phone" data-s="${k}"></div><figcaption><h3>${t}</h3><p>${d}</p></figcaption></figure>`).join('');
const phones=[...document.querySelectorAll('.phone')];
for(const p of phones){const k=p.dataset.s;p.innerHTML=`<div class="scr" role="img" aria-label="${T.find(x=>x[0]==k)[1]}">${S[k]()}</div>`}
// A real screenshot saved as screenshots/<name>.png replaces that screen's drawing, everywhere it appears. Each name
// is requested once (the hero repeats two screens). Once every screen has a real one, the "these are drawings" note goes.
const names=[...new Set(phones.map(p=>p.dataset.s))];let real=0;
for(const k of names){
  const im=new Image();
  im.onload=()=>{
    for(const p of phones.filter(p=>p.dataset.s==k)){const s=im.cloneNode();s.className='shot';s.alt='';p.querySelector('.scr').appendChild(s)}
    if(++real==names.length)document.getElementById('illus').hidden=true;
  };
  im.src='screenshots/'+k+'.png';
}
const F=[['Home screen','Four or five columns, as many rows as fit, and pages that swipe with a gentle spring.'],
 ['Icons your way','Smooth corners, Samsung’s squircle, circles or squares, in Default, Dark, Tinted or Clear. Icon packs work too.'],
 ['Real widgets','Put any app’s widgets on your home screen in small, medium or large. They line up neatly with your icons.'],
 ['Today View','Swipe right for a page of widgets, or set that swipe to open your favourite app instead.'],
 ['Search and gestures','Swipe up to search and down for notifications, or change them. Search finds apps and settings, and does quick maths.'],
 ['Frosted, glass or flat','Pick the look you like, and choose how much blur you want and where.'],
 ['Smooth motion','Apps grow out of their icons and fly back home. Prefer less movement? Turn it down or off.'],
 ['Hidden apps','Tuck apps away out of sight, and bring them back with a tap whenever you need them.'],
 ['Backups','Frost can back up your layout, icons and settings on a schedule to any folder, including cloud ones.']];
document.getElementById('fgrid').innerHTML=F.map(([t,d])=>`<div><h3><i></i>${t}</h3><p>${d}</p></div>`).join('');
const tr=document.getElementById('track');
const step=d=>{const c=tr.querySelector('.shotcard');tr.scrollBy({left:d*(c.offsetWidth+28),behavior:'smooth'})};
document.getElementById('prev').addEventListener('click',()=>step(-1));
document.getElementById('next').addEventListener('click',()=>step(1));
tr.tabIndex=0;tr.setAttribute('aria-label','Frost screens');
tr.addEventListener('keydown',e=>{if(e.key=='ArrowRight'){step(1);e.preventDefault()}if(e.key=='ArrowLeft'){step(-1);e.preventDefault()}});
}
