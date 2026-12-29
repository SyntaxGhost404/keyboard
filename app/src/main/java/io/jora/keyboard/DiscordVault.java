package io.jora.keyboard;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** The credential is never prefilled, logged, or written in clear text. */
class DiscordVault {
    private static final String ALIAS="io.jora.keyboard.discord.v1";
    private static final String PROVIDER="AndroidKeyStore";
    private static final int NONCE=12;
    private KeyStore store()throws GeneralSecurityException,IOException{
        KeyStore store=KeyStore.getInstance(PROVIDER);store.load(null);return store;
    }
    SecretKey key(boolean create)throws GeneralSecurityException,IOException{
        KeyStore store=store();
        if(store.containsAlias(ALIAS))return (SecretKey)store.getKey(ALIAS,null);
        if(!create)throw new KeyStoreException("Missing Discord key");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,PROVIDER);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    String seal(String token,String profile)throws GeneralSecurityException,IOException{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        cipher.updateAAD(profile.getBytes(StandardCharsets.UTF_8));
        byte[] iv=cipher.getIV();
        if(iv.length!=NONCE)throw new GeneralSecurityException("Unsupported IV size");
        byte[] plain=token.getBytes(StandardCharsets.UTF_8);
        try{
            byte[] sealed=cipher.doFinal(plain);
            byte[] result=Arrays.copyOf(iv,NONCE+sealed.length);
            System.arraycopy(sealed,0,result,NONCE,sealed.length);
            return Base64.encodeToString(result,Base64.NO_WRAP);
        }finally{Arrays.fill(plain,(byte)0);}
    }
    String open(String encoded,String profile)throws GeneralSecurityException,IOException{
        byte[] sealed=Base64.decode(encoded,Base64.NO_WRAP);
        if(sealed.length<=NONCE+16)throw new GeneralSecurityException("Invalid stored value");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,sealed,0,NONCE));
        cipher.updateAAD(profile.getBytes(StandardCharsets.UTF_8));
        byte[] plain=cipher.doFinal(sealed,NONCE,sealed.length-NONCE);
        try{return new String(plain,StandardCharsets.UTF_8);}
        finally{Arrays.fill(plain,(byte)0);}
    }
    void erase()throws GeneralSecurityException,IOException{store().deleteEntry(ALIAS);}
}
