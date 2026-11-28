import Foundation
import Vision
import ImageIO

// Index retained footage only. OCR text is a search aid; source frames remain authority.
let paths = CommandLine.arguments.dropFirst()
let names = ["Area", "Cell Block", "Corridors", "Visitor's Room", "Cafeteria", "Kitchen",
    "Shower Room", "Library", "Monitor Room", "Medical Bay", "Yard", "The Courts",
    "Offices", "Head Manager's Office", "Alleyway", "Isolation", "Guard's Gunroom",
    "Guard's Quarters", "Boiler Room", "The Deep", "Basement Corridor", "Stockage"]
for path in paths {
    var result: [String: Any] = ["file": path]
    do {
        guard let source = CGImageSourceCreateWithURL(URL(fileURLWithPath: path) as CFURL, nil),
              let image = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
            throw NSError(domain: "VideoSurvey", code: 1,
                userInfo: [NSLocalizedDescriptionKey: "Cannot decode image"])
        }
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.recognitionLanguages = ["en-US", "zh-Hans"]
        request.usesLanguageCorrection = false
        request.customWords = names
        request.usesCPUOnly = true
        try VNImageRequestHandler(cgImage: image, options: [:]).perform([request])
        result["lines"] = (request.results ?? []).compactMap { observation -> [String: Any]? in
            guard let text = observation.topCandidates(1).first else { return nil }
            return ["text": text.string, "confidence": text.confidence,
                "box": [observation.boundingBox.minX, observation.boundingBox.minY,
                    observation.boundingBox.width, observation.boundingBox.height]]
        }
    } catch {
        result["error"] = String(describing: error)
    }
    let data = try JSONSerialization.data(withJSONObject: result, options: [.sortedKeys])
    FileHandle.standardOutput.write(data)
    FileHandle.standardOutput.write(Data([10]))
}
