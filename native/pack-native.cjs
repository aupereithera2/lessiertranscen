const fs=require('fs'),path=require('path'),crypto=require('crypto');
const root=path.resolve(__dirname,'..');const key=Buffer.from('5ff8506827e654f5ce715e2b2e316b336843ad14f4c2a8582f375750ff4a4aa7','hex');const nonce=crypto.randomBytes(12);
const cipher=crypto.createCipheriv('aes-256-gcm',key,nonce);const plain=fs.readFileSync(path.join(root,'build/native/transcen-vitals.dll'));const encrypted=Buffer.concat([cipher.update(plain),cipher.final()]);
const output=path.join(root,'build/generated/native/META-INF/native');fs.mkdirSync(output,{recursive:true});fs.writeFileSync(path.join(output,'transcen-vitals.bin'),Buffer.concat([nonce,cipher.getAuthTag(),encrypted]));
console.log('Native payload sealed: '+plain.length+' bytes');

const runtime=fs.readFileSync('D:/CLion 2026.2.2/bin/mingw/bin/libwinpthread-1.dll');const rn=crypto.randomBytes(12);const rc=crypto.createCipheriv('aes-256-gcm',key,rn);const re=Buffer.concat([rc.update(runtime),rc.final()]);fs.writeFileSync(path.join(output,'transcen-runtime.bin'),Buffer.concat([rn,rc.getAuthTag(),re]));
