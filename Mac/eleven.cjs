'use strict';
// ElevenLabs de la cuenta del usuario. Los identificadores de Magnific
// (mine:..., catalog:...) no pertenecen a este catálogo.
const models=new Set(['eleven_multilingual_v2','eleven_v3','eleven_v4','eleven_flash_v2_5']);
const validId=s=>typeof s==='string'&&/^[a-zA-Z0-9_-]{1,128}$/.test(s)&&!/^(sk[_-]|AIza|mgf_|fp_)/i.test(s);
function list(rows,safe){
 const byId=new Map();
 for(const v of rows){
  const id=v?.voice_id;
  if(!validId(id)||!safe(id,128)||byId.has(id))continue;
  const name=safe(v.name,100)||id;
  const languages=Array.isArray(v.verified_languages)?v.verified_languages:[];
  const es=languages.find(l=>/^es(?:-|$)/i.test(l?.language)&&/spain|castilian|españ[aol]|es-es/i.test(l?.accent||l?.locale))||
    languages.find(l=>/^es(?:-|$)/i.test(l?.language));
  const lang=safe(v.labels?.language,32);
  const spanish=/^(es|spa|spanish|español|castellano)(?:\b|_|-)/i.test(lang);
  const accent=safe(spanish?v.labels?.accent||es?.accent:es?.accent||v.labels?.accent,48);
  const spain=/castilian|peninsular|spain|españa|castellano|es-es/i.test(accent+' '+lang+' '+safe(es?.locale,20));
  const own=['cloned','professional','generated'].includes(v.category);
  const language=spain?'Español de España':spanish||es?'Español':lang;
  const desc=[language,!spain&&accent,own&&'Mi voz'].filter(Boolean).join(' · ');
  byId.set(id,{id,name,lang:desc,rank:own?0:spain?1:spanish||es?2:3});
 }
 return [...byId.values()].sort((a,b)=>a.rank-b.rank||a.name.localeCompare(b.name,'es')).map(({id,name,lang})=>({id,name,lang}));
}
module.exports={validId,models,list};

