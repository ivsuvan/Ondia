'use strict';
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const DJ=require('../ui/dj.js');

const make=(id,artist,genre,more={})=>({id:String(id),artist,genre,title:'Tema '+id,album:'Álbum de '+artist,duration:190000,...more});
const sequence=(n=50)=>Array.from({length:n},(_,i)=>make(i,'Grupo '+i%4,['Jazz','Hard rock','Electropop','Thrash Metal'][i%4]));
const indices=spots=>spots.map(s=>s.index);
const fixed={interval:1,mode:'fixed',seed:4781};

test('El módulo funciona sin require en el reproductor y expone únicamente DJ',()=>{
    const context={window:{}};
    vm.runInNewContext(fs.readFileSync(require.resolve('../ui/dj.js'),'utf8'),context);
    assert.deepEqual(Object.keys(context.window),['DJ']);
    assert.equal(context.window.DJ.family('POWER-METAL'),'power metal');
    assert.equal(context.window.DJ.parent('symphonic metal'),'heavy metal');
    assert.deepEqual(Object.keys(context.window.DJ),Object.keys(DJ));
});

test('Normalización de géneros, etiquetas ID3v1 y TCON, estilos manuales y datos incompletos',()=>{
    for(const [input,genre,parent] of [
        ['Metal','heavy metal','heavy metal'],['prog metal','metal progresivo','heavy metal'],
        ['(22)','death metal','heavy metal'],['(17)Hard Rock','hard rock','rock'],['#13','pop','pop'],
        ['Pop/Rock','pop rock','pop'],['alternative rock; jazz','rock alternativo','rock'],
        ['techno','techno','electrónica'],['EDM','electrónica','electrónica'],
        [['unknown','Hip Hop/Rap'],'hip hop','hip hop'],['R&B/Soul','R&B','R&B'],
        ['soundtrack','bandas sonoras','bandas sonoras'],['Canción de autor','cantautor','cantautor'],
        ['Héroes del sur','héroes del sur','héroes del sur'],['J-Pop','J-pop','pop']
    ]){
        assert.equal(DJ.family(input),genre);
        assert.equal(DJ.parent(input),parent);
    }
    for(const bad of ['','N/A','Desconocido',null,'unknown','ftp://test.invalid','/Users/a/Documents','<b>abc</b>','12345','a'.repeat(65)]){
        assert.equal(DJ.family(bad),'');
    }
    const queue=[make('a','Café','blues'),make('b','Cafe',''),make('c','Alma','blues')];
    assert.deepEqual(DJ.choices(queue),[{label:'blues',count:3}]);
    assert.deepEqual(DJ.choices(queue,{overrides:{b:''}}),[{label:'blues',count:2}]);
    assert.deepEqual(DJ.choices(queue,{overrides:{b:'pop',c:'pop'}}),[{label:'pop',count:2}]);
    assert.equal(queue[1].genre,'');
    assert.deepEqual(DJ.choices([make('a','Café','hip hop'),make('b','Cafe',''),make('c','Cafe','blues')]),[]);
});

test('Tandas completas con la categoría de apertura y sin convertir un artista en género',()=>{
    const queue=[
        make('a','Uno','power metal'),make('b','Dos','heavy'),make('c','Tres','metalcore'),
        make('d','Uno','rock'),make('e','Dos','hard rock'),make('f','Tres','rock clásico'),
        make('g','Uno',''),make('h','Uno',''),make('i','Tres',''),make('i','Tres',''),null
    ].map(t=>t&&Object.freeze({...t,album:''}));
    const byId=new Map(queue.filter(Boolean).map(m=>[m.id,m]));
    const all=DJ.plan(Object.freeze(queue),{preferred:'heavy metal',blockSize:3});
    assert.equal(all.ids.length,9);assert.equal(new Set(all.ids).size,9);
    assert.equal(all.blocks[0].label,'heavy metal');
    let start=0;
    for(const b of all.blocks){
        assert.equal(start,b.start);assert.equal(b.count,3);
        assert(!['Uno','Dos','Tres'].includes(b.label));
        for(const id of all.ids.slice(start,start+b.count))
            assert.equal(DJ.parent(byId.get(id).genre)||'mezcla libre',b.label);
        start+=b.count;
    }
    assert.equal(start,9);
    assert.deepEqual(DJ.plan([]),{ids:[],blocks:[]});
});

test('En modo mixto, las etiquetas de un único intérprete se pueden cruzar por energía',()=>{
    const tracks=sequence(32).map((t,i)=>({...t,pulse:i<16?'ritmo tranquilo':'ritmo intenso'}));
    for(const blockMode of ['mix','energy']){
        const {ids,blocks}=DJ.plan(tracks,{blockMode,blockSize:4});
        assert.equal(new Set(ids).size,32);
        for(const b of blocks){
            assert.equal(b.reason,'pulse');assert.equal(b.count,4);
            const songs=ids.slice(b.start,b.start+b.count).map(id=>tracks[+id]);
            assert(songs.every(x=>x.pulse===b.label));
            assert.equal(new Set(songs.map(t=>t.artist)).size,4);
        }
    }
    const synthetic=[make('a','a','',{measuredBpm:77}),make('b','b','',{energy:.29}),make('c','c','',{measuredBpm:160}),make('d','d','',{energy:.82})];
    assert.equal(DJ.choices(synthetic,{blockMode:'energy'}).length,2);
    const tags=synthetic.map(({measuredBpm,...t})=>({...t,bpm:measuredBpm}));
    assert.equal(DJ.choices(tags,{blockMode:'energy'}).length,0);
    assert(DJ.plan(sequence(),{blockMode:'energy'}).blocks.every(b=>b.label==='mezcla libre'));
});

test('Sin artistas seguidos al programar bloques impares, ni pérdidas al variar su tamaño',()=>{
    for(const n of [2,3,7,13,16,31,99,128]){
        const rows=sequence(n).map((q,i)=>({...q,genre:'rock',artist:'Grupo '+i%2}));
        for(const blockSize of [0,2,3,4,5,6,7,8]){
            const {ids,blocks}=DJ.plan(rows,{blockSize});
            assert.equal(ids.length,n);assert.equal(new Set(ids).size,n);
            assert(blocks.every(b=>b.count>=2&&b.count<=8));
            for(let i=1;i<ids.length;i++)assert.notEqual(rows[+ids[i]].artist,rows[+ids[i-1]].artist);
        }
    }
    const large=sequence(5000).map((t,i)=>({...t,artist:'Grupo '+i%73}));
    const {ids,blocks}=DJ.plan(large);
    assert.equal(ids.length,large.length);
    assert.equal(new Set(ids).size,large.length);
    assert.equal(blocks.reduce((sum,b)=>sum+b.count,0),large.length);
});

test('Programación anticipada estable. La cadencia fija, aleatoria y automática toma en cuenta la cola real',()=>{
    const q=sequence(80);
    assert.deepEqual(indices(DJ.schedule(q,0,{interval:3})),[3,6]);
    assert.deepEqual(indices(DJ.schedule(q,5,{interval:3,anchor:5})),[8,11]);
    assert.deepEqual(indices(DJ.schedule(q,4,{interval:10})),[10]);
    assert.deepEqual(indices(DJ.schedule(q,-1,{interval:3})),[0,3,6]);
    assert.deepEqual(indices(DJ.schedule(q,78,fixed)),[79]);
    assert.deepEqual(DJ.schedule(q,79,fixed),[]);
    assert.deepEqual(DJ.schedule(q,0,{enabled:false}),[]);
    assert.deepEqual(DJ.schedule([],0),[]);
    assert.deepEqual(DJ.schedule(q,0,fixed),DJ.schedule(q,0,fixed));
    assert.deepEqual(DJ.schedule(q,1,fixed,[DJ.schedule(q,0,fixed)[0]]).slice(0,7),DJ.schedule(q,0,fixed).slice(1));
    for(const options of [{mode:'random',min:2,max:4,seed:332},{mode:'auto',seed:334}]){
        const full=[];
        for(let i=0;i<q.length;i+=8)full.push(...indices(DJ.schedule(q,i,options)));
        const projected=[];
        for(let i=0;i<q.length;i++)if(DJ.schedule(q,i,options)[0]?.index===i+1)projected.push(i+1);
        assert.deepEqual(projected,full);
        const gaps=full.slice(1).map((n,i)=>n-full[i]);
        assert(gaps.every(n=>n>=2&&n<=(options.max||6)));
        assert(new Set(gaps).size>1);
    }
});

test('El DJ anuncia el bloque en la cabecera y deja sonar juntas las canciones siguientes',()=>{
    const q=sequence();
    const blocks=[{start:0,count:3,label:'heavy metal',reason:'genre'},{start:3,count:4,label:'rock',reason:'genre'},{start:7,count:3,label:'ritmo tranquilo',reason:'pulse'}];
    const scheduled=DJ.schedule(q,-1,{...fixed,blocks});
    assert.deepEqual(indices(scheduled),[0,3,7]);
    assert(scheduled.every(p=>p.kind==='block'));
    assert.equal(scheduled[1].id,'3');
    assert.deepEqual(indices(DJ.schedule(q,3,{...fixed,blocks})),[7]);
    const heavy=DJ.schedule(q,-1,{...fixed,blocks,length:'short'})[0];
    assert.match(heavy.script,/heavy metal/i);
    assert.equal(heavy.length,'short');
});

test('Voces locales con tonos, duración variable, memoria, saludo personal y dedicatorias',()=>{
    const q=sequence(145);
    for(const style of ['fun','night','music','close']){
        const history=[];
        for(let i=0;i<q.length;i+=8){
            const args={...fixed,style,station:'El salón',listener:'Álex',dedication:'Para quienes oyen música de madrugada'};
            const results=DJ.schedule(q,i,args,history);
            for(const p of results){
                assert(p.intent&&p.script&&p.id===q[p.index].id);
                assert(!p.script.includes('undefined'));
                assert(p.script.length<=425);assert(p.script.split(' ').length<=60);
                assert(!(history.at(-1)?.length==='long'&&p.length==='long'));
                assert(!history.slice(-6).some(old=>old.script===p.script));
                history.push(p);
            }
        }
        assert(history.some(p=>p.kind==='link'));
        assert(history.some(p=>p.kind==='joke'));
        assert(history.some(p=>p.kind==='detail'));
        assert(history.some(p=>p.script.includes('Álex')||p.script.includes('de madrugada')));
        assert.equal(new Set(history.map(h=>h.length)).size,3);
        const quick=DJ.schedule(q,0,{...fixed,style,length:'short'});
        assert(quick.every(p=>p.script.split(' ').length<=8));
    }
});

test('Las anécdotas locales solo se usan para la ficha exacta y no se repiten al precargar',()=>{
    const q=Array.from({length:10},(_,i)=>make(i,'Queen','rock'));
    const seen=[];
    for(let i=1;i<=30&&!seen.length;i++){
        const match=DJ.schedule(q,0,{...fixed,seed:i,style:'music'}).find(x=>x.fact);
        if(match)seen.push(match);
    }
    assert.equal(seen.length,1);assert.match(seen[0].sourceUrl,/^https:\/\//);
    assert(seen[0].script.includes(seen[0].fact));
    assert(!DJ.schedule(q,0,fixed,seen).some(p=>p.fact));
    assert(!DJ.schedule(q.map(t=>({...t,artist:'Queen Tribute'})),0,fixed).some(p=>p.fact));
    const s=DJ.now(make('a','Foo','rock',{title:'file:///Users/x/a.mp3',album:'https://test.invalid'}),null,null,{station:'https://test.invalid'});
    assert(s.script&&!s.script.includes('://'));assert.equal(s.title,'');
});

test('La estimación acústica distingue los pulsos de formas de onda sintéticas sin almacenar audio',()=>{
    for(const hz of [8000,22050,44100]){
        for(const tempo of [55,76,108,132,161,180,192]){
            const wave=Float32Array.from({length:hz*6},(_,i)=>Math.sin(i/hz*2*Math.PI*180)*Math.exp(-((i/hz)%(60/tempo))*28));
            const a=DJ.analyse(wave,hz);
            assert(Math.abs(a.bpm-tempo)<=2,'BPM '+tempo+', estimados '+a.bpm);
            assert(a.energy>0&&a.energy<=1);
            assert.equal(a.pulse,tempo<90?'ritmo tranquilo':tempo>125?'ritmo intenso':'medio tiempo');
            assert.equal(DJ.analyse(wave.map(x=>x*.015),hz).pulse,a.pulse);
        }
    }
    for(const invalid of [null,[],new Float32Array(50000),new Float32Array(40000).fill(NaN)])
        assert.deepEqual(DJ.analyse(invalid,8000),{pulse:'',energy:0,bpm:0});
});


test('Los turnos fijos y aleatorios pueden anticiparse hasta doce canciones',()=>{
    const q=sequence(50);
    for(const n of [1,10,11,12])for(const options of [
        {mode:'fixed',interval:n},{mode:'random',min:n,max:n}
    ]){
        assert.equal(DJ.schedule(q,0,options)[0].index,n);
        assert.equal(DJ.schedule(q,n-1,options)[0].index,n);
        assert.equal(DJ.schedule(q,n,options)[0].index,2*n);
    }
});
test('Un corte pide brevedad y el DJ evita alusiones a chistes interrumpidos',()=>{
    const q=sequence(8);
    const cut={interrupted:true,kind:'joke',form:'joke-el triángulo',
        script:'El instrumento más difícil de tocar es el triángulo. Te despistas un segundo y has ido para nada.'};
    for(let seed=1;seed<25;seed++){
        const options={...fixed,seed,length:'long',style:'fun',maxSpots:2};
        const future=DJ.schedule(q,0,options,[cut]);
        assert.equal(future[0].length,'short');
        assert(future[0].script.split(' ').length<=8);
        assert(!future.some(h=>h.form==='recall-el triángulo'));
    }
});

test('El aleatorio del DJ crea arcos completos y utiliza energía, estilo y pulso medidos',()=>{
    const rng=()=>.4;
    const ids=Array.from({length:20},(_,i)=>'id'+i);
    const profiles=ids.map((id,i)=>({id,artist:'Banda '+i,genre:'House',measuredBpm:65+5*i,energy:(i+1)/20}));
    const tracks=new Map(profiles.map(t=>[t.id,t]));
    const phases=ids.map((_,i)=>DJ.sessionMood(i,ids.length));
    assert.deepEqual([...new Set(phases)],['Apertura','Subida','Cima','Respiro','Cierre']);
    assert.equal(DJ.sessionMood(21,40),'Apertura');
    for(const kind of ['audio','estilo']){
        if(kind==='estilo')for(const t of tracks.values()){
            t.genre=t.energy<.35?'Acústica':t.energy<.60?'Indie':t.energy<.80?'Dance':'Metal';
            delete t.measuredBpm;delete t.energy;
        }
        const sorted=DJ.arrange([...ids].reverse(),tracks,0,20,new Set(),{},rng);
        const avg=label=>{
            const group=sorted.filter((_,i)=>phases[i]===label);
            return group.reduce((sum,id)=>sum+Number(id.slice(2)),0)/group.length;
        };
        assert.ok(avg('Cima')>avg('Apertura')+6,kind);
        assert.ok(avg('Cima')>avg('Subida'),kind);
        assert.ok(avg('Cima')>avg('Respiro'),kind);
        assert.ok(avg('Cima')>avg('Cierre'),kind)
    }
});
test('El planificador evita repeticiones y conserva peticiones y duplicados con trabajo acotado',()=>{
    const base=Array.from({length:50000},(_,i)=>'t'+i);
    base[8]=base[5];
    const pins=new Set([4,7,1000]);
    let lookups=0;
    const tracks={get(id){lookups++;return {id,artist:'Banda '+Math.floor(Number(id.slice(1))/8)}}};
    const next=DJ.arrange([...base],tracks,4,20,pins,{},()=>.5);
    assert.ok(lookups<=90,'no recorrer toda la biblioteca');
    assert.deepEqual(next.slice(0,4),base.slice(0,4));
    for(const at of pins)assert.equal(next[at],base[at]);
    assert.deepEqual(next.slice(90),base.slice(90));
    assert.deepEqual([...next].sort(),[...base].sort());
    for(let i=5;i<24;i++)if(!pins.has(i))
        assert.notEqual(tracks.get(next[i]).artist,tracks.get(next[i-1]).artist);
});
