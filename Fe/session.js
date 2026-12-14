// Keep a private tab session unless the student explicitly remembers this device.
const tokenKey = "smartedu_access_token";
const authStore = sessionStorage.getItem(tokenKey) ? sessionStorage : localStorage;

function saveLogin(session, remember) {
  const store = remember && session.role === "STUDENT" ? localStorage : sessionStorage;
  for (const area of [sessionStorage, localStorage]) {
    for (const key of [tokenKey, "smartedu_user", "smartedu_expiry"]) area.removeItem(key);
  }
  store.setItem("smartedu_expiry", String(Date.parse(session.expiresAt)));
  store.setItem("smartedu_user", JSON.stringify({
    id: session.userId, fullName: session.fullName, username: session.username,
    email: session.email, role: session.role
  }));
  store.setItem(tokenKey, session.accessToken);
}

function watchSession(base, token) {
  if (!token) return;
  const banner = document.createElement("div");
  banner.setAttribute("role","alert");
  banner.style.cssText="position:fixed;bottom:18px;left:50%;transform:translateX(-50%);background:#172644;color:white;padding:14px;border-radius:12px;z-index:99999;width:max-content;max-width:94vw";
  banner.innerHTML='<span></span> <button type="button" style="padding:8px;cursor:pointer;color:#162952;background:white;border-radius:6px">Gia hạn phiên</button>';
  banner.hidden=true;
  document.body.append(banner);
  let busy=false, last=0, active=!document.hidden;
  const changed=()=>authStore.getItem(tokenKey)!==token;
  function expire(){
    if (!changed()) {
      authStore.removeItem(tokenKey);
      authStore.removeItem("smartedu_user");
      authStore.removeItem("smartedu_expiry");
    }
    location.replace("super_index.html?expired=1");
  }
  async function renew(){
    if (busy || changed()) return;
    busy=true;
    active=false;
    last=Date.now();
    try {
      const response=await fetch(base+"/api/auth/keep-alive",{method:"POST",headers:{Authorization:"Bearer "+token}});
      if (changed()) return;
      if (response.status===401) return expire();
      if (!response.ok) throw Error();
      const until=Date.parse((await response.json()).data);
      if (!Number.isFinite(until)) throw Error();
      if (!changed()) authStore.setItem("smartedu_expiry",String(until));
      banner.hidden=true;
    } catch {
      active=true;
      banner.firstChild.textContent="Chưa gia hạn được. Kiểm tra kết nối và thử lại.";
      banner.hidden=false;
    } finally {busy=false;}
  }
  function check(){
    if(changed()) return location.reload();
    const until=Number(authStore.getItem("smartedu_expiry"));
    const left=until-Date.now();
    if(until && left<=0 && !busy) return expire();
    if(until && left<=300000){
      banner.firstChild.textContent="Phiên đăng nhập còn dưới "+Math.max(1,Math.ceil(left/60000))+" phút.";
      banner.hidden=false;
    }
    if(active && !document.hidden && Date.now()-last>=60000) renew();
  }
  for(const name of ["pointerdown","keydown","scroll","input"]) {
    document.addEventListener(name,event=>{if(event.isTrusted && !document.hidden){active=true;check();}},{capture:true,passive:true});
  }
  banner.lastChild.onclick=renew;
  document.addEventListener("visibilitychange",check);
  setInterval(check,15000);
  check();
}
