'use strict';

const {randomBytes, pbkdf2, createCipheriv, createDecipheriv} = require('node:crypto');
const derive = require('node:util').promisify(pbkdf2);

// Mismo formato binario que BackupCodec.java. La cabecera completa es AAD.
// v1 = ONDIABK + 01 | sal (16) | IV (12) | JSON UTF-8 cifrado | etiqueta (16).
const MAGIC = Buffer.from('ONDIABK\x01', 'ascii');
const SALT=16, IV=12, TAG=16, HEADER=MAGIC.length+SALT+IV;
const MAX_BYTES=32*1024*1024, MAX_PLAIN=MAX_BYTES-HEADER-TAG;
const INVALID='Contraseña incorrecta o copia dañada.';
const SIZE='La copia supera el límite de 32 MB.';

function validate(password) {
  if(typeof password!=='string' || password.length<8 || password.length>1024)
    throw Error('Usa una contraseña de entre 8 y 1024 caracteres.');
  if(/[\uD800-\uDFFF]/u.test(password)) throw Error('Vuelve a escribir la contraseña.');
}

async function makeCipher(factory,header,password) {
  const phrase=Buffer.from(password,'utf8');
  let key;
  try {
    const salt=header.subarray(MAGIC.length,MAGIC.length+SALT);
    key=await derive(phrase,salt,600000,32,'sha256');
    const cipher=factory('aes-256-gcm',key,header.subarray(HEADER-IV),{authTagLength:TAG});
    cipher.setAAD(header);
    return cipher;
  } finally {
    phrase.fill(0);
    if(key)key.fill(0);
  }
}

async function encrypt(json,password) {
  validate(password);
  if(!Buffer.isBuffer(json) || !json.length) throw Error('No hay datos para guardar.');
  if(json.length>MAX_PLAIN) throw Error(SIZE);
  try {
    const header=Buffer.concat([MAGIC,randomBytes(SALT+IV)]);
    const cipher=await makeCipher(createCipheriv,header,password);
    return Buffer.concat([header,cipher.update(json),cipher.final(),cipher.getAuthTag()]);
  } catch {
    throw Error('No se pudo cifrar la copia de Ondia.');
  }
}

async function decrypt(file,password) {
  validate(password);
  if(!Buffer.isBuffer(file) || file.length<=HEADER+TAG) throw Error('La copia está incompleta.');
  if(file.length>MAX_BYTES) throw Error(SIZE);
  if(!file.subarray(0,MAGIC.length).equals(MAGIC)) throw Error('El archivo no es una copia compatible de Ondia.');
  let pending;
  try {
    const cipher=await makeCipher(createDecipheriv,file.subarray(0,HEADER),password);
    cipher.setAuthTag(file.subarray(file.length-TAG));
    pending=cipher.update(file.subarray(HEADER,file.length-TAG));
    // update() aún no ha autenticado los datos. Solo final() valida la copia.
    const end=cipher.final();
    if(!end.length)return pending;
    const complete=Buffer.concat([pending,end]);
    pending.fill(0);
    end.fill(0);
    return complete;
  } catch {
    if(pending)pending.fill(0);
    throw Error(INVALID);
  }
}

module.exports={encrypt,decrypt,MAX_BYTES,MAX_PLAIN};
