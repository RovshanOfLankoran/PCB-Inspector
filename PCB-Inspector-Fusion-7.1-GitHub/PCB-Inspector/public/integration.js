const names=["Пропуск отверстия", "Выкус края", "Разрыв дорожки", "Перемычка дорожек", "Выступ меди", "Посторонняя медь", "Возможная перемычка припоя", "Признаки коррозии", "Возможное слияние BGA", "Возможная пустота BGA", "Возможный налёт на пайке", "Потемнение в зоне пайки","Пропуск шарика BGA (вручную)"];
const explanations=[
 "Сверьте наличие отверстия с чертежом.","Проверьте ширину проводника в месте выемки.",
 "Проверьте непрерывность проводника.","Исключите штатное соединение дорожек.",
 "Проверьте зазор до соседнего проводника.","Исключите штатную площадку или маркировку.",
 "Сверьте соединение соседних контактов со схемой.","Исключите загрязнение и цветовой блик.",
 "Проверьте разделение соседних шариков BGA.","Проверьте светлое ядро на рентгенограмме.",
 "Исключите отражение и остатки флюса.","Проверьте участок при другом освещении.",
 "Сверьте позицию с картой выводов корпуса. Штатные пустые места не являются дефектом."
];
function methodText(r){
 return 'Fusion 7.1 · '+(r.method==='bga'?'Рентген BGA · Проверены слияния и пустоты. Наличие шариков проверяйте вручную по карте выводов.':'Фото платы'+(r.detailed?' · подробный поиск':''));
}
async function postLocal(path,body){
  const response=await fetch('/api/'+path,{method:'POST',headers:{'X-PCB':'1'},body});
  if(!response.ok)throw Error('HTTP '+response.status);
  return response.json();
}
function provenance(o){
  return o.manual?'Оператор':'Fusion 7.1 · балл '+o.score.toFixed(3)+(o.originalClass!==undefined?' · исходный класс '+names[o.originalClass]:'');
}
function cropFinding(o){
  const c=el('crop'),g=c.getContext('2d'),s=Math.min(6,c.width/(o.w+24),c.height/(o.h+24));
  g.fillStyle='#152c25';g.fillRect(0,0,c.width,c.height);
  g.save();g.translate(c.width/2,c.height/2);g.scale(s,s);
  g.drawImage(scene.c,-o.x-o.w/2,-o.y-o.h/2);
  g.strokeStyle='#ff9568';g.lineWidth=1/s;g.strokeRect(-o.w/2,-o.h/2,o.w,o.h);g.restore();
}
function initTools(){
  el('yolo').onclick=()=>annotations('yolo');
  el('coco').onclick=()=>annotations('coco');
  el('localSave').hidden=false;
  el('engineStatus').textContent='Проверка моделей…';
  fetch('/api/health').then(r=>r.json()).then(s=>{
    el('engineStatus').textContent=s.neural?'Fusion 7.1 · модели загружены':'Fusion 7.1 · веса недоступны';
  }).catch(()=>el('engineStatus').textContent='Запустите Start.cmd');
  el('localSave').onclick=async()=>{
    try{const response=await postLocal('report',saveReport(true));message('Сохранено в '+response.file)}
    catch{message('Запись не удалась. Скачайте HTML через браузер.')}
  };
  el('reclass').replaceChildren(...Array.from(el('manualClass').options,o=>o.cloneNode(true)));
  el('reclass').onchange=e=>{
    const o=result.out[selected];o.originalClass??=o.cls;o.cls=Number(e.target.value);setDirty();refresh();
  };
  document.addEventListener('keydown',e=>{
    if(!result||e.ctrlKey||e.metaKey||e.altKey||document.querySelector('dialog[open]')||
       e.target.matches('input,textarea,select'))return;
    if(e.code==='KeyH')el('boxes').click();
    if(e.code==='KeyZ')el('fit').click();
    if(['1','2','3'].includes(e.key)&&selected>=0){
      el('verdict').value=['pending','ok','no'][+e.key-1];el('verdict').onchange();
    }
    if(e.key.startsWith('Arrow')&&result.out.length){
      e.preventDefault();el('filter').value='all';
      const d=['ArrowRight','ArrowDown'].includes(e.key)?1:-1;
      selectFinding(selected<0?0:(selected+d+result.out.length)%result.out.length);
    }
  });
  canvas.addEventListener('wheel',e=>{if(e.ctrlKey||e.metaKey)return;
    e.preventDefault();el(e.deltaY<0?'zoomIn':'zoomOut').click()},{passive:false});
}

function annotations(format){
  const boxes=result.out.filter(o=>o.state==='ok');
  if(!boxes.length){message('Сначала подтвердите хотя бы одну находку.');return}
  const W=scene.ow,H=scene.oh;
  const regions=boxes.map(o=>{
    const {x,y,w,h}=geometry(o);
    return [x,y,Math.min(w,W-x),Math.min(h,H-y)];
  });
  const base=scene.name.replace(/\.[^.]+$/,'');
  if(format==='yolo'){
    const lines=regions.map(([x,y,w,h],i)=>[boxes[i].cls,(x+w/2)/W,(y+h/2)/H,w/W,h/H].join(' '));
    download(new Blob([lines.join('\n')+'\n'],{type:'text/plain'}),base+'.txt');
  }else{
    const doc={images:[{id:1,file_name:scene.name,width:W,height:H}],
      categories:names.map((name,id)=>({id,name})),
      annotations:regions.map((bbox,i)=>({id:i+1,image_id:1,category_id:boxes[i].cls,
        bbox,area:bbox[2]*bbox[3],iscrowd:0}))};
    download(new Blob([JSON.stringify(doc,null,2)],{type:'application/json'}),base+'.coco.json');
  }
}
