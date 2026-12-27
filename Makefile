# Android app of a release (docs/APP_UPDATE.md)
.PHONY: apk apk-send

# Download the newest release build and ask whether all phones get it. Another one: make apk TAG=v0.11.0-pilot
apk:
	@deployment/scripts/app-release.sh get $(TAG)

# Offer the version downloaded last to all phones
apk-send:
	@deployment/scripts/app-release.sh send
