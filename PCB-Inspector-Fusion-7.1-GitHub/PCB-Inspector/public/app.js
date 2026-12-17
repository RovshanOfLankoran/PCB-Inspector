const el=id=>document.getElementById(id);
const canvas=el("view"), ctx=canvas.getContext("2d"), labels={pending:"К проверке",ok:"Подтверждено",no:"Отклонено"};
let scene=null,result=null,selected=-1,tab="sample",showBoxes=true,zoom=1,generation=0,busy=false;
function workCanvas(w,h){let c=document.createElement("canvas");c.width=w;c.height=h;return c}
function esc(s){return String(s).replace(/[&<>"']/g,ch=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[ch]))}
function download(blob,name){let u=URL.createObjectURL(blob),a=document.createElement("a");a.href=u;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(u),30000)}

function announce(msg){el("status").textContent=msg}
function cancel(){generation++;busy=false}
function hasReview(){return result?.out.some(o=>o.state!=="pending")}
function approve(){return mayReplace()}
function resetResult(){clearSession();message("");result=null;selected=-1;el("filter").value="all";el("notice").textContent=""}
function imagePixels(s){return s.c.getContext("2d").getImageData(0,0,s.c.width,s.c.height).data}
async function analysis(){
  cancel();resetResult();
  if(!scene){refresh();return}
  const ticket=generation,requestedMode=el("mode").value,detailed=el("detailed").checked;
  busy=true;announce("Fusion 7.1 обрабатывает снимок…");refresh();
  try{
    const header=new DataView(new ArrayBuffer(6));
    header.setUint16(0,scene.c.width);header.setUint16(2,scene.c.height);
    header.setUint8(4,{auto:0,optical:1,bga:2}[requestedMode]);
    header.setUint8(5,Number(detailed));
    const response=await postLocal("analyze",new Blob([header,imagePixels(scene)]));
    if(ticket!==generation)return;
    busy=false;el('engineStatus').textContent='Fusion 7.1 · модели загружены';
    if(!response.mode){error("Нейросеть не распознала плату или сетку BGA. Проверьте режим и выберите более чёткий кадр.");return}
    const out=response.hits.map(([cls,score,x,y,w,h])=>({cls,score,x,y,w,h,state:"pending",source:"Fusion 7.1"}));
    result={out,method:response.mode===2?"bga":"optical",requestedMode,detailed,date:new Date().toLocaleString("ru-RU")};
    announce("Нейросетевой анализ завершён");refresh();
  }catch(e){
    if(ticket!==generation)return;
    el('engineStatus').textContent='Fusion 7.1 · анализ недоступен';
    error("Не удалось получить результат Fusion 7.1. Проверьте запуск Start.cmd и наличие весов в JAR. "+e.message);
  }
}
function error(msg){busy=false;announce("Требуется внимание");el("notice").textContent=msg;refresh()}
async function load(file){
  if(!file)return;if(file.size>40*1024*1024){error("Максимальный размер файла — 40 МБ.");return}if(!approve())return;
  cancel();resetResult();scene=null;const ticket=generation;busy=true;el("notice").textContent="";announce("Загрузка изображения…");refresh();
  const url=URL.createObjectURL(file);
  try{let img=new Image();img.src=url;await img.decode();if(ticket!==generation)return;
    let ow=img.naturalWidth,oh=img.naturalHeight,scale=Math.min(1,1400/Math.max(ow,oh));
    if(Math.min(ow,oh)*scale<24)throw Error("Слишком маленький кадр для анализа.");
    const c=workCanvas(Math.round(ow*scale),Math.round(oh*scale)),g=c.getContext("2d");g.fillStyle="#fff";g.fillRect(0,0,c.width,c.height);g.drawImage(img,0,0,c.width,c.height);
    scene={name:file.name,ow,oh,c};zoom=1;tab="sample";analysis()
  }catch(e){if(ticket===generation)error(e.name==="EncodingError"?"Файл не удалось прочитать как изображение.":e.message)}
  finally{URL.revokeObjectURL(url)}
}
async function demo(){
  const ticket=generation;
  try{
    const r=await fetch('/bga.png');
    if(!r.ok)throw Error();
    const b=await r.blob();
    if(ticket!==generation)return;
    await load(new File([b],"Пример BGA.png",{type:"image/png"}));
  }catch{if(ticket===generation)error("Не удалось загрузить пример с сервера.")}
}
function geometry(o){const sx=scene.ow/scene.c.width,sy=scene.oh/scene.c.height,x=Math.floor(o.x*sx),y=Math.floor(o.y*sy);return{x,y,w:Math.ceil((o.x+o.w)*sx)-x,h:Math.ceil((o.y+o.h)*sy)-y}}
function paint(c,s,boxes,highlight){c.width=s.c.width;c.height=s.c.height;const g=c.getContext("2d");g.drawImage(s.c,0,0);if(!boxes||!result)return;
  result.out.forEach((o,i)=>{let color=o.state==="ok"?"#69eda8":o.state==="no"?"#c7cbd0":"#ff9568";if(i===highlight)color="#66ecff";g.strokeStyle=color;g.lineWidth=i===highlight?3:2;g.strokeRect(o.x-2,o.y-2,o.w+4,o.h+4);g.font="bold 12px monospace";const text=String(i+1),tw=g.measureText(text).width+6,x=Math.min(o.x,c.width-tw),y=Math.max(0,o.y-17);g.fillStyle=color;g.fillRect(x,y,tw,15);g.fillStyle="#15271d";g.fillText(text,x+3,y+12)})}
function redraw(){if(!scene)return;const vp=el("viewport"),s=scene;paint(canvas,s,tab==="sample"&&showBoxes,selected);
 const fit=Math.min(vp.clientWidth,window.innerHeight*.62*s.c.width/s.c.height);canvas.style.width=Math.max(1,fit*zoom)+"px";el("fit").textContent=zoom===1?"По размеру":Math.round(zoom*100)+"%"}
function row(o,i){let g=geometry(o);return '<tr class="'+(i===selected?'active':'')+'" data-id="'+i+'"><td>'+String(i+1).padStart(2,'0')+'</td><td><button class="rowbtn">'+names[o.cls]+'</button></td><td class="mono">'+g.x+', '+g.y+'</td><td><span class="badge '+o.state+'">'+labels[o.state]+'</span></td></tr>'}
function refresh(){
 el("method").textContent=result?methodText(result):"";el("mode").disabled=busy||archiveBusy;
 el("welcome").hidden=!!scene;el("viewport").hidden=!scene;
 el("caption").textContent=scene?scene.name:"Область осмотра";el("size").textContent=scene?scene.ow+" × "+scene.oh+" px":"";
 el("sname").textContent=scene?scene.name:"Снимок не выбран";el("replace").textContent=scene?"Заменить":"Загрузить";el("detailed").disabled=busy;el("run").disabled=!scene||busy;
 for(const id of ["sampleTab","zoomOut","zoomIn","fit"])el(id).disabled=!scene;
 el("boxes").disabled=!result||tab!=="sample";el("sampleTab").setAttribute("aria-pressed",tab==="sample");el("boxes").setAttribute("aria-pressed",showBoxes&&!!result&&tab==="sample");
 el("yolo").disabled=el("coco").disabled=el("localSave").disabled=el("export").disabled=el("png").disabled=!result||busy;
 const found=result?.out||[];el("total").textContent=result?found.length:"—";el("pending").textContent=result?found.filter(o=>o.state==="pending").length:"—";el("verified").textContent=result?found.filter(o=>o.state==="ok").length:"—";
 const filter=el("filter").value;let visible=found.map((o,i)=>filter==="all"||o.state===filter?row(o,i):"").join("");
 el("rows").innerHTML=visible;el("list").hidden=!visible;el("empty").hidden=!!visible;el("empty").textContent=busy?"Идёт обработка…":result?(found.length?"В выбранном статусе находок нет.":"При заданных параметрах кандидатов нет. Для вывода о годности нужна проверка."):"Здесь появятся участки, найденные при анализе.";
 let o=found[selected];el("detail").hidden=!o;if(o){el("dtype").textContent="№ "+(selected+1)+" · "+names[o.cls];cropFinding(o);el("reclass").value=o.cls;el("desc").textContent=provenance(o)+" · "+explanations[o.cls];el("verdict").value=o.state}
 archiveControls();redraw();
}
function selectFinding(i){selected=i;tab="sample";showBoxes=true;refresh();if(i>=0){let o=result.out[i],vp=el("viewport"),scale=canvas.getBoundingClientRect().width/canvas.width;vp.scrollLeft=Math.max(0,(o.x+o.w/2)*scale-vp.clientWidth/2);vp.scrollTop=Math.max(0,(o.y+o.h/2)*scale-vp.clientHeight/2)}}
el("rows").onclick=e=>{const tr=e.target.closest("tr[data-id]");if(tr)selectFinding(Number(tr.dataset.id))};
canvas.onclick=e=>{if(markMode||!result||!showBoxes||tab!=="sample")return;let r=canvas.getBoundingClientRect(),x=(e.clientX-r.left)*canvas.width/r.width,y=(e.clientY-r.top)*canvas.height/r.height;let i=result.out.findIndex(o=>x>=o.x-3&&x<=o.x+o.w+3&&y>=o.y-3&&y<=o.y+o.h+3);if(i>=0){el("filter").value="all";selectFinding(i);el("rows").querySelector(".active")?.scrollIntoView({block:"nearest"})}};
el("verdict").onchange=()=>{if(result?.out[selected]){result.out[selected].state=el("verdict").value;setDirty();refresh()}};
el("filter").onchange=()=>{selected=-1;refresh()};
function annotated(){let c=workCanvas(1,1);paint(c,scene,true,-1);return c}
function saveReport(local=false){if(!result)return;const rows=result.out.map((o,i)=>{let g=geometry(o);return '<tr><td>'+(i+1)+'</td><td>'+names[o.cls]+'</td><td>'+labels[o.state]+'</td><td>'+[g.x,g.y,g.w,g.h].join(', ')+'</td><td>'+explanations[o.cls]+'<br>'+esc(o.note||'')+'</td><td>'+esc(provenance(o))+'</td></tr>'}).join("");
 const summary="Всего "+result.out.length+" · подтверждено "+result.out.filter(o=>o.state==="ok").length+" · отклонено "+result.out.filter(o=>o.state==="no").length+" · к проверке "+result.out.filter(o=>o.state==="pending").length;
 const report='<!doctype html><html lang="ru"><meta charset="utf-8"><title>Отчёт PCB Inspector</title><style>body{max-width:1100px;margin:32px auto;padding:15px;color:#193428;font:15px/1.5 system-ui}h1{border-bottom:3px solid #798e54;padding-bottom:10px}img{max-width:100%;max-height:65vh}table{width:100%;border-collapse:collapse}td,th{padding:7px;border-bottom:1px solid #ccd6cb;text-align:left}tr{break-inside:avoid}</style><h1>Отчёт инспекции платы</h1><h2>'+esc(scene.name)+'</h2><p>'+esc(result.date)+' · PCB Inspector Fusion 7.1</p><p>'+summary+'</p><p>'+esc(methodText(result))+' · исходник '+scene.ow+' × '+scene.oh+' · анализ '+scene.c.width+' × '+scene.c.height+'</p><img alt="Разметка обнаруженных участков" src="'+annotated().toDataURL()+'"><p>Координаты в пикселях исходника, от верхнего левого угла. Каждый выделенный участок требует проверки с учётом вида изображения. Для заключения о годности требуется независимая проверка.</p><table><tr><th>№</th><th>Гипотеза</th><th>Решение оператора</th><th>x, y, w, h</th><th>Проверка и комментарий</th><th>Источник</th></tr>'+rows+'</table></html>';
 if(local===true)return report;download(new Blob([report],{type:"text/html;charset=utf-8"}),"PCB-report.html")}
el("export").onclick=saveReport;el("png").onclick=()=>annotated().toBlob(b=>{if(b)download(b,"PCB-inspection.png")});
el("choose").onclick=el("replace").onclick=()=>el("file").click();el("file").onchange=e=>{const f=e.target.files[0];e.target.value="";load(f)};
el("demo").onclick=demo;
el("mode").onchange=()=>{if(!scene)return;if(!approve()){el("mode").value=result?.requestedMode||"auto";return}analysis()};
el("run").onclick=()=>{if(approve())analysis()};
el("sampleTab").onclick=()=>{tab="sample";refresh()};el("boxes").onclick=()=>{showBoxes=!showBoxes;refresh()};
el("zoomOut").onclick=()=>{zoom=Math.max(.5,zoom/1.5);redraw()};el("zoomIn").onclick=()=>{zoom=Math.min(8,zoom*1.5);redraw()};el("fit").onclick=()=>{zoom=1;redraw()};window.addEventListener("resize",redraw);
el("guide").onclick=()=>el("help").showModal();el("closeHelp").onclick=()=>el("help").close();
const drop=el("drop");drop.ondragover=e=>{e.preventDefault();drop.classList.add("over")};drop.ondragleave=()=>drop.classList.remove("over");drop.ondrop=e=>{e.preventDefault();drop.classList.remove("over");load(e.dataTransfer.files[0],false)};
function boardArt(){
 const g=el("art").getContext("2d");g.translate(231,148);g.transform(.96,.19,-.42,.87,0,0);g.fillStyle="#234437";g.strokeStyle="#97bc88";g.lineWidth=2;g.beginPath();g.roundRect(-158,-97,316,194,12);g.fill();g.stroke();
 for(let i=0;i<10;i++){let y=-67+i*14;g.strokeStyle=i%3===0?"#d6dfa2":"#769678";g.lineWidth=2.5;g.beginPath();g.moveTo(-125,y);g.lineTo(-100+(i%3)*11,y);g.lineTo(-65,y*.55);g.lineTo(-37,y*.55);g.stroke();g.beginPath();g.arc(-128,y,3.6,0,7);g.stroke();g.beginPath();g.moveTo(32,y*.55);g.lineTo(70+(i%2)*12,y*.55);g.lineTo(94,y);g.lineTo(129,y);g.stroke();g.strokeRect(130,y-3,6,6)}
 g.fillStyle="#152c23";g.fillRect(-34,-41,69,82);g.strokeRect(-34,-41,69,82);g.fillStyle="#bada90";g.beginPath();g.arc(-23,-29,3,0,7);g.fill();
 for(const x of [-143,143])for(const y of [-82,82]){g.beginPath();g.arc(x,y,4,0,7);g.stroke()}
}
initArchive();initTools();boardArt();refresh();

// Browsers expose copied image pixels through the paste event.
document.addEventListener("paste", event => {
  const items = Array.from(event.clipboardData?.items || []);
  const image = items.find(item => item.kind === "file" && item.type.startsWith("image/"))?.getAsFile();
  if (!image) return;
  event.preventDefault();
  load(image, false);
});
