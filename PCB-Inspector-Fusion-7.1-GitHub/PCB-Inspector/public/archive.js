"use strict";
// IndexedDB records belong to this browser profile and origin.
let sessionId=null, savedRevision=0, dirty=false, archiveBusy=false, markMode=false, startPoint=null;
let openPromise;
const newId=()=>globalThis.crypto?.randomUUID?.()||Array.from(crypto.getRandomValues(new Uint32Array(4)),v=>v.toString(16).padStart(8,'0')).join('');
function database(){
  if(!openPromise)openPromise=new Promise((resolve,reject)=>{
    const req=indexedDB.open('pcb-fusion-71',1);
    req.onupgradeneeded=()=>{req.result.createObjectStore('inspections',{keyPath:'id'});req.result.createObjectStore('entries',{keyPath:'id'})};
    req.onerror=()=>reject(req.error);req.onblocked=()=>reject(Error("Закройте другие вкладки архива."));
    req.onsuccess=()=>{const db=req.result;db.onversionchange=()=>{db.close();openPromise=null};resolve(db)};
  }).catch(err=>{openPromise=null;throw err});return openPromise;
}
async function transact(stores,mode,operation){
  const db=await database();return new Promise((resolve,reject)=>{
    const tx=db.transaction(stores,mode);let value,reason;
    tx.oncomplete=()=>resolve(value);tx.onabort=()=>reject(reason||tx.error||Error("Запись отменена."));
    operation(tx,v=>{value=v},e=>{reason=e;tx.abort()});
  });
}
async function getRecords(store,id){return transact([store],'readonly',(tx,set)=>{const s=tx.objectStore(store);const req=id?s.get(id):s.getAll();req.onsuccess=()=>set(req.result)})}
function blobOf(c){return new Promise((resolve,reject)=>c.toBlob(b=>b?resolve(b):reject(Error("Не удалось подготовить изображение.")),'image/png'))}
async function packScene(s){if(!s)return null;const {name,ow,oh,c}=s;return {name,ow,oh,blob:await blobOf(c)}}
async function unpackScene(s){if(!s)return null;const bitmap=await createImageBitmap(s.blob);const c=workCanvas(bitmap.width,bitmap.height);c.getContext('2d').drawImage(bitmap,0,0);bitmap.close();return {name:s.name,ow:s.ow,oh:s.oh,c}}
function setDirty(){dirty=true;el('archiveSave').textContent='Сохранить осмотр'}
function clearSession(){sessionId=null;savedRevision=0;dirty=false;markMode=false;startPoint=null}
function mayReplace(){return !dirty||confirm("Изменения текущего осмотра ещё не сохранены в архиве. Продолжить?")}
function message(t){el('archiveMsg').textContent=t}
async function saveSession(){
  if(!result||busy||archiveBusy)return;archiveBusy=true;refresh();
  const active=result,id=sessionId||newId(),expected=savedRevision;
  try{
    const snapshot=structuredClone(active);
    const sample=await packScene(scene);
    const data={id,scene:sample,result:snapshot,revision:expected+1};
    const entry={id,name:sample.name,updated:new Date().toISOString(),total:snapshot.out.length,reviewed:snapshot.out.filter(o=>o.state!=='pending').length};
    await transact(['entries','inspections'],'readwrite',(tx,set,fail)=>{
      const store=tx.objectStore('inspections'),req=store.get(id);
      req.onsuccess=()=>{if((req.result?.revision||0)!==expected){fail(Error("Осмотр изменён в другой вкладке. Откройте его из архива повторно."));return}store.put(data);tx.objectStore('entries').put(entry)};
    });
    if(result===active){sessionId=id;savedRevision=expected+1;dirty=JSON.stringify(result.out)!==JSON.stringify(snapshot.out);message(dirty?"Сохранена версия до последних правок.":"Осмотр сохранён в этом браузере.")}
  }catch(e){message("Не удалось сохранить. "+e.message+" Вы можете скачать HTML или JSON.")}finally{archiveBusy=false;refresh()}
}
async function listArchive(){
  const list=el('archiveList');list.replaceChildren();el('archiveStatus').textContent="Загрузка…";
  try{const items=await getRecords('entries');el('archiveStatus').textContent=items.length?'Сохранено осмотров: '+items.length:'Сохранённых осмотров пока нет.';
    for(const entry of items.sort((a,b)=>b.updated.localeCompare(a.updated))){
      let item=document.createElement('div');item.className='file entry';const label=document.createElement('span');label.textContent=entry.name+' · '+new Date(entry.updated).toLocaleString('ru-RU')+' · проверено '+entry.reviewed+'/'+entry.total;
      const open=document.createElement('button');open.textContent='Открыть';open.onclick=()=>restoreSession(entry.id);
      const del=document.createElement('button');del.textContent='Удалить';del.onclick=async()=>{if(!confirm("Удалить сохранённый осмотр «"+entry.name+"»?"))return;try{await transact(['inspections','entries'],'readwrite',tx=>{tx.objectStore('entries').delete(entry.id);tx.objectStore('inspections').delete(entry.id)});if(entry.id===sessionId){sessionId=null;savedRevision=0;setDirty()}await listArchive()}catch(e){el('archiveStatus').textContent=e.message}};
      item.append(label,open,del);list.append(item)
    }
  }catch(e){el('archiveStatus').textContent="Архив недоступен. "+e.message}
}
async function restoreSession(id){
  if(archiveBusy||!mayReplace())return;archiveBusy=true;cancel();const ticket=generation;
  try{const data=await getRecords('inspections',id);if(!data)throw Error("Осмотр удалён.");const s=await unpackScene(data.scene);
    if(ticket!==generation)return;clearSession();sessionId=id;savedRevision=data.revision;scene=s;result=data.result;
    selected=-1;zoom=1;tab='sample';showBoxes=true;el('filter').value='all';el('mode').value=result.requestedMode;el('detailed').checked=result.detailed;
    el('archiveDialog').close();el('notice').textContent='';message("");announce("Осмотр открыт из архива")
  }catch(e){el('archiveStatus').textContent=e.message}finally{archiveBusy=false;refresh()}
}
function exportData(){
  if(!result)return;
  const doc={schema:'pcb-fusion/7.1',engine:'Fusion 7.1',created:result.date,image:scene.name,width:scene.ow,height:scene.oh,analysisWidth:scene.c.width,analysisHeight:scene.c.height,
    method:result.method,methodNote:methodText(result),detailed:result.detailed,requestedMode:result.requestedMode,
    findings:result.out.map((o,i)=>({number:i+1,class:names[o.cls],originalClass:names[o.originalClass],source:o.manual?'operator':o.source,status:o.state,score:o.score===undefined?undefined:Number(o.score.toFixed(4)),note:o.note||'',...geometry(o)}))};
  download(new Blob([JSON.stringify(doc,null,2)],{type:'application/json'}),'PCB-inspection.json');
}
function point(e){const r=canvas.getBoundingClientRect();return {x:Math.max(0,Math.min(canvas.width-1,Math.floor((e.clientX-r.left)*canvas.width/r.width))),y:Math.max(0,Math.min(canvas.height-1,Math.floor((e.clientY-r.top)*canvas.height/r.height)))}}
function markEvents(){
  canvas.addEventListener('pointerdown',e=>{if(!markMode||!result)return;e.preventDefault();startPoint=point(e);canvas.setPointerCapture(e.pointerId)});
  canvas.addEventListener('pointermove',e=>{if(!markMode||!startPoint)return;const end=point(e);redraw();ctx.strokeStyle='#66ecff';ctx.lineWidth=2;ctx.strokeRect(startPoint.x,startPoint.y,end.x-startPoint.x,end.y-startPoint.y)});
  canvas.addEventListener('pointercancel',()=>{startPoint=null;redraw()});
  canvas.addEventListener('pointerup',e=>{if(!markMode||!startPoint||!result)return;let a=startPoint,b=point(e);startPoint=null;
    let w=Math.abs(a.x-b.x)+1,h=Math.abs(a.y-b.y)+1;if(w<2||h<2){redraw();return}
    const cls=Number(el('manualClass').value);result.out.push({x:Math.min(a.x,b.x),y:Math.min(a.y,b.y),w,h,cls,manual:true,state:'ok',note:''});
    markMode=false;el('filter').value='all';setDirty();selectFinding(result.out.length-1)
  });
}
function archiveControls(){
  el('archiveSave').disabled=!result||busy||archiveBusy;el('archiveSave').textContent=sessionId&&!dirty?'Сохранено · обновить':'Сохранить осмотр';
  el('json').disabled=!result||busy;el('mark').disabled=!result||busy;el('mark').setAttribute('aria-pressed',markMode);el('manualTools').hidden=!markMode;
  canvas.style.touchAction=markMode?'none':'auto';canvas.style.cursor=markMode?'crosshair':'default';
  if(result?.out[selected]&&document.activeElement!==el('note'))el('note').value=result.out[selected].note||'';
}
function initArchive(){
  for(const [i,name] of names.entries()){const opt=document.createElement('option');opt.value=i;opt.textContent=name;el('manualClass').append(opt)}
  el('archiveOpen').onclick=()=>{el('archiveDialog').showModal();listArchive()};el('archiveClose').onclick=()=>el('archiveDialog').close();
  el('archiveSave').onclick=saveSession;el('json').onclick=exportData;
  el('mark').onclick=()=>{markMode=!markMode;startPoint=null;tab='sample';showBoxes=true;refresh()};
  el('note').oninput=()=>{if(result?.out[selected]){result.out[selected].note=el('note').value;setDirty()}};
  markEvents();window.addEventListener('beforeunload',e=>{if(dirty){e.preventDefault();e.returnValue=''}})
}
