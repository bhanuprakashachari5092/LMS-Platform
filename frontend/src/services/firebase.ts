import { initializeApp, getApps, type FirebaseApp } from 'firebase/app';
import { getAuth, type Auth } from 'firebase/auth';
import {
  getFirestore,
  initializeFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  type Firestore,
} from 'firebase/firestore';
import { getStorage, type FirebaseStorage } from 'firebase/storage';

const cleanEnv = (val?: string): string => {
  if (!val) return '';
  return val.trim().replace(/^["']|["']$/g, '');
};

const env = (typeof import.meta !== 'undefined' && import.meta.env) ? import.meta.env : (typeof process !== 'undefined' && process.env ? (process.env as any) : {});

const rawAppId = cleanEnv(env.VITE_FIREBASE_APP_ID);
const safeAppId = rawAppId ? (rawAppId.startsWith('1:') ? rawAppId : `1:${rawAppId}`) : '';

const safeAuthDomain = cleanEnv(env.VITE_FIREBASE_AUTH_DOMAIN);

const firebaseConfig = {
  apiKey: cleanEnv(env.VITE_FIREBASE_API_KEY),
  authDomain: safeAuthDomain,
  projectId: cleanEnv(env.VITE_FIREBASE_PROJECT_ID),
  storageBucket: cleanEnv(env.VITE_FIREBASE_STORAGE_BUCKET),
  messagingSenderId: cleanEnv(env.VITE_FIREBASE_MESSAGING_SENDER_ID),
  appId: safeAppId,
  measurementId: cleanEnv(env.VITE_FIREBASE_MEASUREMENT_ID),
};

let app: FirebaseApp | undefined;
let auth: Auth | undefined;
let db: Firestore | undefined;
let storage: FirebaseStorage | undefined;

if (firebaseConfig.apiKey && firebaseConfig.projectId) {
  try {
    app =
      getApps().find((firebaseApp) => firebaseApp.name === '[DEFAULT]') ??
      initializeApp(firebaseConfig);

    auth = getAuth(app);
    try {
      db = initializeFirestore(app, {
        localCache: persistentLocalCache({
          tabManager: persistentMultipleTabManager(),
        }),
      });
    } catch {
      db = getFirestore(app);
    }
    storage = getStorage(app);
  } catch (error) {
    console.warn('⚠️ Firebase initialization skipped or failed:', error);
  }
}

export {
  app,
  auth,
  db,
  storage,
  firebaseConfig,
};

export default app;