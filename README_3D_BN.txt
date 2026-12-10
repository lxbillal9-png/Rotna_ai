রত্না — 3D অ্যাভাটার (v3.6 / v12)

অবস্থা: কোড যুক্ত হয়েছে, কিন্তু মডেল ফাইল (ratna.glb) ZIP-এ ছিল না এবং আমি Build চালিয়ে পরীক্ষা করতে পারিনি।
মডেল না দিলে অ্যাপ আগের 2D অর্ব/মুখই দেখাবে (কোনো ফিচার নষ্ট হয়নি)।

১) মডেল বসান
   ফাইলটির নাম ratna.glb রেখে এখানে দিন:  app/src/main/assets/models/ratna.glb
   প্রস্তাবিত: Ready Player Me (ARKit blendshape + viseme সহ, "full body" বা "half body"), আকার ৫–১৫ MB।
   (লাইসেন্স নিজে যাচাই করুন। Sketchfab/Mixamo/VRoid মডেলে ARKit-নামের morph না থাকলে মুখ নড়বে না।)

২) Build
   GitHub-এ পুশ করুন → Actions > Build APK > Ratna-APK। এরর এলে "ভুলের তালিকা" ধাপের লেখা আমাকে পাঠান।
   APK শুধু arm64-v8a (Redmi 12C ঠিক আছে)। নতুন নির্ভরতা: Filament 1.56.0 (APK ~১০ MB বাড়বে)।

৩) কী কাজ করবে (মডেলে যা থাকলে)
   - চোখের পলক, হাসি/দুঃখ/অবাক/রাগ/চিন্তার ভ্রু-ঠোঁট-চোখ : ARKit-নামের morph target থাকলে (eyeBlinkLeft, jawOpen, mouthSmileLeft, browInnerUp ...)
   - ঠোঁট/চোয়াল: রত্নার আসল কণ্ঠের জোর (RatnaState.level) থেকে। এটি Amplitude-ভিত্তিক; অক্ষর/ধ্বনি-ভিত্তিক নিখুঁত লিপ-সিঙ্ক নয়।
   - মাথা দোলা: মডেলে "Head" নামের হাড় থাকলে।
   - হাতের ইশারা/শরীরের নড়াচড়া: GLB-তে Animation ক্লিপ থাকলে, নামে idle / talk(speak,gesture) / listen দেখে। না থাকলে হাত নড়বে না।
   - Listening/Thinking/Speaking/Idle: RatnaState.Phase অনুযায়ী মুখের ভাব ও মাথার গতি বদলায়।
   - মডেলে কী কী পাওয়া গেল তা Logcat-এ "Avatar3D" ট্যাগে লেখা হয়।

৪) টিউনিং: Avatar3DView.kt-এর নিচে CAM_TARGET_Y / CAM_EYE_Y / CAM_DIST (ফ্রেমিং) ও AMBIENT (আলো)।

৫) পরিবেশ: নিয়ন বেগুনি ব্যাকগ্রাউন্ড অ্যাপের আগের HUD ব্যাকগ্রাউন্ডই (3D-র পেছনে স্বচ্ছ)। আলাদা 3D নিয়ন ঘর যোগ করা হয়নি।


=== v3.7 আপডেট (নতুন ratna.glb যুক্ত) ===
- app/src/main/assets/models/ratna.glb = অপটিমাইজড মডেল (2.35 MB; আসল 33.32 MB)। আসল ফাইল ZIP-এর বাইরে আলাদা রাখা আছে (ratna_ORIGINAL_backup.glb)।
- অপটিমাইজেশন: তিনটি 4096² PNG টেক্সচার → JPEG (BaseColor 2048, Normal 2048, Metal/Rough 1024)। Mesh (~50k ত্রিভুজ) অপরিবর্তিত।
- এই GLB-তে হাড়, Morph Target ও Animation ক্লিপ নেই (পরীক্ষা করে নিশ্চিত)। তাই চোখের পলক/ঠোঁট/মুখের ভাব/হাতের ইশারা আসল অর্থে চলবে না।
  পরিবর্তে Avatar3DView.kt-এ পুরো মডেলের নড়াচড়া যোগ হয়েছে: শ্বাস, দোলা, কথা বলার সময় মাথা নোয়ানো, আবেগ অনুযায়ী হেলানো, শোনার সময় কাত হওয়া।
  আসল মুখ/হাতের অ্যানিমেশনের জন্য মডেলে Rig + ARKit Blendshape যোগ করে (Blender/Ready Player Me) একই নামে ratna.glb বদলালেই কোড নিজে থেকে কাজ করবে।
- Idle অবস্থায় রেন্ডার ~20fps, কথা/শোনার সময় ~30fps (তাপ/ব্যাটারি)।
- GitHub Actions এখন Debug APK ছাড়াও Release APK (Ratna-APK-release) বানায়; Release দ্রুত ও কম গরম হওয়ার কথা — ফোনে যাচাই করুন।
- Build/ফোনে পরীক্ষা এখনও করা হয়নি।
