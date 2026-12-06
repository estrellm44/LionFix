// FIXME: Store requests until backed end connected
const requests = [
    {
        //Sample request
        id: 1,
        description: "Broken light in entrance",
        category: "Safety",
        campus: "Main campus",
        building: "Library",
        specific_location: "Front Entrance",
        status: "Submitted",
        createdTime: "2026-11-01",

        aiRecommendation: {
            category: "Maintenance",
            priority: "High",
            department: "Facilities"
        },

        duplicateCandidateId: 2,
        attachmentUrl: "Light.png",
    },

    {
        id: 2,
        description: "Broken light in entrance",
        category: "Electrical",
        campus: "Main campus",
        building: "Library",
        specific_location: "Front Entrance",
        status: "Assigned",
        createdTime: "2026-11-02"
    },

    {
        id: 3,
        description: "Broken light in entrance",
        category: "Electrical",
        campus: "Main campus",
        building: "Library",
        specific_location: "Front Entrance",
        status: "Resolved",
        createdTime: "2026-10-01",
        resolutionNote: "Replaced the damaged light and tested it."
    },

    {
        id: 4,
        description: "Broken light in entrance",
        category: "Electrical",
        campus: "Main campus",
        building: "Library",
        specific_location: "Front Entrance",
        status: "In Progress", 
        createdTime: "2026-01-01",
        additionalComments: "The light above the library’s front entrance is out.",

        messages: [
            {
                type: "inquiry",
                author: "Facilities staff",
                text: "Which entrance has the broken light?",
                postedAt: "2026-11-12T14:30:00",
                needsReply: true,
                replies: []
            },

            {
                type: "update",
                author: "Facilities staff",
                text: "A technician has been assigned and will check the light tomorrow morning.",
                postedAt: "2026-12-12T14:30:00"
            },

            {
                type: "update",
                author: "Facilities staff",
                text: "Fixed entrance light.",
                postedAt: "2026-13-12T14:30:00"
            }
        ],

        assignedStaffId: 1,
        priority: "High",

        aiRecommendation: {
            category: "Maintenance",
            priority: "High",
            department: "Facilities"
        },
    },

    {
        id: 5,
        description: "Broken light in entrance",
        category: "Technology",
        campus: "Main campus",
        building: "Library",
        specific_location: "Front Entrance",
        status: "Assigned",
        createdTime: "2026-09-10",
        observedTime: "Nov 1, 2026, 3:15 PM",
        additionalComments: "The light above the library’s front entrance is out.",
        assignedStaffId: 1,
        priority: "High",
        
    },
 
];

// Add reports submitted through the form (temporary until the backend exists).
try {
    const saved = JSON.parse(
        localStorage.getItem("lionfix-submitted-requests") || "[]"
    );
    if (Array.isArray(saved)) requests.push(...saved);
} catch {
    // Ignore unreadable saved data.
}