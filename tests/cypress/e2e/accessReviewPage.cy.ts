import {createSite, deleteSite, enableModule} from '@jahia/cypress';
import {checkAccessibility, openPage, openTab, PANEL, readDownload, REVIEW, row} from '../support/page';

const SITE = 'accessReviewPageSite';

describe('Access review: messages, keyboard and window size', () => {
    before(() => {
        // An earlier run that was stopped can leave its data
        deleteSite(SITE);
        createSite(SITE, {templateSet: 'dx-base-demo-templates', serverName: 'access-review-page.local', locale: 'en'});
        enableModule('content-reports-react', SITE);
    });

    after(() => {
        cy.logout();
        deleteSite(SITE);
    });

    beforeEach(() => {
        // One session for all tests: a license can limit the number of logged-in users
        cy.loginAndStoreSession();
        openPage(SITE);
    });

    it('says when no user has the name', () => {
        cy.get(PANEL).find('input').type('nobody-has-this-name');
        cy.contains('button', 'Find').click();

        cy.contains('[role="status"]', 'No user found').should('be.visible');
    });

    it('asks for a name when the field is empty', () => {
        cy.contains('button', 'Find').click();

        cy.contains('[role="alert"]', 'Enter a user name').should('be.visible');
        cy.get(PANEL).find('input').should('have.attr', 'aria-invalid', 'true');
        checkAccessibility();
    });

    it('keeps the lines after an error, and reads again', () => {
        openTab('By role');
        row('/users/root').should('be.visible');
        // JContent sends requests of its own: break only those of this view. The browser can try a lost request again
        let isBroken = true;
        cy.intercept('POST', '**/modules/graphql', request => {
            if (isBroken && JSON.stringify(request.body).includes('ContentReportsAccessReviewRole')) {
                request.destroy();
            }
        });
        cy.contains('button', 'Read again').click();
        cy.contains('[role="alert"]', 'The data could not be read').should('be.visible');
        row('/users/root').should('be.visible');
        checkAccessibility();
        cy.then(() => {
            isBroken = false;
        });
        cy.contains('button', 'Read again').click();

        cy.get('[role="alert"]').should('not.exist');
        row('/users/root').should('be.visible');
    });

    it('refuses a wrong number of days and keeps the table', () => {
        openTab('Unused accounts');
        cy.get(PANEL).find('input[type="checkbox"]').uncheck();
        cy.contains('button', 'Apply').click();
        cy.get(`${PANEL} tbody tr`).should('have.length.at.least', 1);
        cy.get(PANEL).find('input[inputmode="numeric"]').clear();
        cy.get(PANEL).find('input[inputmode="numeric"]').type('0');
        cy.contains('button', 'Apply').click();

        cy.contains('[role="alert"]', 'from 1 to 36500').should('be.visible');
        cy.get(PANEL).find('input[inputmode="numeric"]').should('have.attr', 'aria-invalid', 'true');
        cy.get(`${PANEL} tbody tr`).should('have.length.at.least', 1);
        checkAccessibility();
    });

    it('moves between the tabs with the keyboard', () => {
        cy.contains('[role="tab"]', 'By user').focus();
        cy.focused().trigger('keydown', {key: 'ArrowLeft'});
        cy.focused().should('contain', 'Unused accounts').and('have.attr', 'aria-selected', 'false');
        cy.focused().click();
        cy.focused().should('contain', 'Unused accounts').and('have.attr', 'aria-selected', 'true');
        cy.focused().trigger('keydown', {key: 'ArrowLeft', altKey: true});
        cy.focused().should('contain', 'Unused accounts');
        cy.focused().trigger('keydown', {key: 'Home'});

        cy.focused().should('contain', 'By user');
        cy.get('[role="tab"][tabindex="0"]').should('have.length', 1);
    });

    it('warns when a part of the review could not be read', () => {
        cy.intercept('POST', '**/modules/graphql', request => {
            if (JSON.stringify(request.body).includes('ContentReportsAccessReviewRole')) {
                request.continue(response => {
                    const view = response.body.data.admin.contentReportsAccessReview.view;
                    view.gaps = {complete: false, unreadableEntries: 2, unreadableTokens: 0, lostLogin: '2027-01-31T10:00:00Z', unreadableGroups: ['/groups/lost']};
                });
            }
        });
        openTab('By role');

        cy.contains('[role="status"]', 'This review is not complete').should('be.visible');
        cy.contains(`${PANEL} li`, 'could not be read: 2').should('be.visible');
        cy.contains(`${PANEL} li`, 'A login could not be recorded, last on Jan 31, 2027').should('be.visible');
        cy.contains(`${PANEL} li`, '/groups/lost').should('be.visible');
        checkAccessibility();
        cy.contains('button', 'Export').click();
        readDownload('role-full-administrator', '-incomplete').should('contain', '/users/root');
    });

    it('fits a narrow window', () => {
        cy.viewport(1024, 768);
        openTab('Unused accounts');
        cy.get(PANEL).find('input[type="checkbox"]').uncheck();
        cy.contains('button', 'Apply').click();
        cy.get(`${PANEL} tbody tr`).should('have.length.at.least', 1);
        cy.get(REVIEW).should($section => {
            expect($section[0].scrollWidth, 'only the table scrolls sideways').to.be.at.most($section[0].clientWidth);
        });
    });
});
