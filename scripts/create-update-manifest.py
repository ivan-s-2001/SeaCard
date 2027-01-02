import hashlib,json,pathlib,re,sys
metadata=pathlib.Path(sys.argv[1]).read_text()
match=re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",metadata)
assert match and match[1]=='ru.ivansmirnov.karman' and re.fullmatch(r'\d+\.\d+\.\d+',match[3])
dist=pathlib.Path('dist'); assets={}
for name in ('Karman-arm64.apk','Karman-universal.apk'):
    file=dist/name
    with file.open('rb') as src: digest=hashlib.file_digest(src,'sha256').hexdigest()
    assets[name]={'sha256':digest,'bytes':file.stat().st_size}
manifest={'packageName':match[1],'versionCode':int(match[2]),'versionName':match[3],'tag':'v'+match[3],'certificateSha256':sys.argv[2],'assets':assets}
(dist/'Karman-update.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
