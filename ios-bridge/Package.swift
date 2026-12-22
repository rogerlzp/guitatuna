// swift-tools-version: 5.9
import Foundation
import PackageDescription

let packageDir = URL(fileURLWithPath: #filePath).deletingLastPathComponent().path
let engineIncludeDir = "\(packageDir)/../android-app/app/src/main/cpp/engine/include"

let package = Package(
    name: "DaishuAudioEngineBridge",
    platforms: [
        .macOS(.v13),
        .iOS(.v15)
    ],
    products: [
        .library(
            name: "DaishuAudioEngineBridge",
            targets: ["DaishuAudioEngineBridge"]
        )
    ],
    targets: [
        .target(
            name: "CDaishuAudioEngine",
            publicHeadersPath: "include",
            cxxSettings: [
                .unsafeFlags([
                    "-std=c++17",
                    "-O2",
                    "-I\(engineIncludeDir)"
                ])
            ]
        ),
        .target(
            name: "DaishuAudioEngineBridge",
            dependencies: ["CDaishuAudioEngine"]
        ),
        .testTarget(
            name: "DaishuAudioEngineBridgeTests",
            dependencies: ["DaishuAudioEngineBridge"]
        )
    ],
    cxxLanguageStandard: .cxx17
)
