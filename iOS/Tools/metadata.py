from pathlib import Path
import plistlib
root = Path(__file__).resolve().parents[1] / 'Apple'
def write(name, obj):
    (root/name).write_bytes(plistlib.dumps(obj,sort_keys=False))
def scene(name, delegate):
    return [dict(UISceneClassName=name, UISceneConfigurationName=delegate,
                 UISceneDelegateClassName='$(PRODUCT_MODULE_NAME).'+delegate)]
scenes={'UIWindowSceneSessionRoleApplication': scene('UIWindowScene','MainScene')}
orientations=['UIInterfaceOrientation'+d for d in ['Portrait','LandscapeLeft','LandscapeRight']]
base=dict(OndiaGoogleClientID='$(ONDIA_GOOGLE_CLIENT_ID)',OndiaGoogleProject='$(ONDIA_GOOGLE_PROJECT)',
          CFBundleName='$(PRODUCT_NAME)',CFBundleDevelopmentRegion='es', CFBundleDisplayName='Ondia',
          CFBundleExecutable='$(EXECUTABLE_NAME)',CFBundleIdentifier='$(PRODUCT_BUNDLE_IDENTIFIER)',
          CFBundleInfoDictionaryVersion='6.0',CFBundlePackageType='APPL',
          CFBundleShortVersionString='$(MARKETING_VERSION)',CFBundleVersion='$(CURRENT_PROJECT_VERSION)',
          LSRequiresIPhoneOS=True,UILaunchScreen={},UIBackgroundModes=['audio'],
          UISupportedInterfaceOrientations=orientations,
          UIApplicationSceneManifest=dict(UIApplicationSupportsMultipleScenes=True,UISceneConfigurations=scenes),
          NSLocalNetworkUsageDescription='Ondia se conecta al servidor de música o de voz que elijas en tu red local.')
base['UIAppFonts']=sorted(p.name for p in (root.parent/'Resources').glob('*.ttf'))
base['UISupportedInterfaceOrientations~ipad']=orientations+['UIInterfaceOrientationPortraitUpsideDown']
base["UTExportedTypeDeclarations"]=[dict(UTTypeIdentifier="es.ivsu.ondia.backup",UTTypeConformsTo=["public.data"],UTTypeDescription="Copia cifrada de Ondia",UTTypeTagSpecification={"public.filename-extension":["ondia"]})]
write('Info.plist',base)
scenes['CPTemplateApplicationSceneSessionRoleApplication']=scene('CPTemplateApplicationScene','CarPlayScene')
write('Info-CarPlay.plist',base)
write('CarPlay.entitlements',{'com.apple.developer.carplay-audio':True})
write('PrivacyInfo.xcprivacy',dict(NSPrivacyTracking=False,NSPrivacyTrackingDomains=[],NSPrivacyCollectedDataTypes=[],
    NSPrivacyAccessedAPITypes=[dict(NSPrivacyAccessedAPIType='NSPrivacyAccessedAPICategory'+category, NSPrivacyAccessedAPITypeReasons=[reason])
                              for category,reason in [('SystemBootTime','35F9.1'),('FileTimestamp','C617.1'),('UserDefaults','CA92.1')]]))
