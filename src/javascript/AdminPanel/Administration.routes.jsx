import {registry} from '@jahia/ui-extender';
import React from 'react';
import ServerAccessReview from './ServerAccessReview';

/** The page about the whole server. The pages about one site are in jContent. */
export const registerAdministrationRoutes = () => {
    registry.add('adminRoute', 'contentReportReact-accessReview', {
        targets: ['administration-server-usersAndRoles:30'],
        isSelectable: true,
        icon: window.jahia.moonstone.toIconComponent('Pie'),
        label: 'contentReportReact:menu.accessReview',
        // Like the GraphQL fields
        requiredPermission: 'admin',
        render: () => <ServerAccessReview/>
    });
};
